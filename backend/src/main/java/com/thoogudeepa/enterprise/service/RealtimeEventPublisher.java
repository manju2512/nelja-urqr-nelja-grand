package com.thoogudeepa.enterprise.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.thoogudeepa.enterprise.config.AppProperties;
import com.thoogudeepa.enterprise.domain.entity.OutboxEvent;
import com.thoogudeepa.enterprise.domain.enums.StaffRole;
import com.thoogudeepa.enterprise.dto.RealtimeEvent;
import com.thoogudeepa.enterprise.repository.OutboxEventRepository;
import com.thoogudeepa.enterprise.security.AuthenticatedUser;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.locks.ReentrantLock;

@Service
public class RealtimeEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(RealtimeEventPublisher.class);
    private static final int MAX_RETRIES = 10;
    private static final int MAX_SSE_CLIENTS = 300;

    private record LockedEmitter(SseEmitter emitter, ReentrantLock lock, AuthenticatedUser user) {}

    private final OutboxEventRepository outboxRepo;
    private final AppProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final Set<LockedEmitter> sseEmitters = ConcurrentHashMap.newKeySet();
    private final ConcurrentLinkedQueue<String> publishedOutboxIds = new ConcurrentLinkedQueue<>();
    // CallerRunsPolicy provides backpressure instead of silently dropping SSE events under burst load
    private final ExecutorService dispatchExecutor = new ThreadPoolExecutor(
            4, 8, 60L, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(1000),
            new ThreadPoolExecutor.CallerRunsPolicy()
    );

    public RealtimeEventPublisher(OutboxEventRepository outboxRepo, AppProperties properties, ObjectMapper objectMapper) {
        this.outboxRepo = outboxRepo;
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    }

    public SseEmitter registerSseClient(AuthenticatedUser user) {
        if (sseEmitters.size() >= MAX_SSE_CLIENTS) {
            SseEmitter rejected = new SseEmitter(1000L);
            rejected.complete();
            return rejected;
        }
        SseEmitter emitter = new SseEmitter(0L);
        LockedEmitter wrapped = new LockedEmitter(emitter, new ReentrantLock(), user);
        sseEmitters.add(wrapped);
        emitter.onCompletion(() -> sseEmitters.remove(wrapped));
        emitter.onTimeout(() -> sseEmitters.remove(wrapped));
        emitter.onError(e -> sseEmitters.remove(wrapped));
        wrapped.lock().lock();
        try {
            emitter.send(SseEmitter.event().name("connected").data(Map.of("status", "CONNECTED", "ts", Instant.now().toString())));
        } catch (Exception ignored) {
            sseEmitters.remove(wrapped);
        } finally {
            wrapped.lock().unlock();
        }
        return emitter;
    }

    public void broadcastAll(String type, String tableNumber, Integer seatNumber, Map<String, Object> payload) {
        broadcastInternal(type, tableNumber, seatNumber, payload, false);
    }

    private void broadcastInternal(String type, String tableNumber, Integer seatNumber, Map<String, Object> payload, boolean forceManagerOnly) {
        boolean managerOnly = forceManagerOnly || isManagerOnlyEvent(type);
        String outboxId = "EVT-" + UUID.randomUUID().toString().substring(0, 10).toUpperCase();
        Map<String, Object> enriched = new LinkedHashMap<>();
        if (payload != null) enriched.putAll(payload);
        enriched.put("eventId", outboxId);

        RealtimeEvent event = RealtimeEvent.of(type, tableNumber, seatNumber, enriched);
        String json = toJson(event);

        OutboxEvent outbox = new OutboxEvent();
        outbox.setId(outboxId);
        outbox.setEventType(type);
        outbox.setChannel(managerOnly ? "manager:all" : (tableNumber != null ? "table:" + tableNumber : "floor:all"));
        outbox.setTableNumber(tableNumber);
        outbox.setSeatNumber(seatNumber);
        Object sid = payload != null ? payload.get("sessionId") : null;
        if (sid != null) outbox.setSessionId(String.valueOf(sid));
        outbox.setPayloadJson(json);
        outbox.setPublished(!properties.getCentrifugo().isEnabled());
        if (!properties.getCentrifugo().isEnabled()) {
            outbox.setPublishedAt(Instant.now());
        }
        outboxRepo.save(outbox);

        Runnable dispatchTask = () -> dispatchExecutor.submit(() -> deliverNow(outboxId, event, json, tableNumber, managerOnly));
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    dispatchTask.run();
                }
            });
        } else {
            dispatchTask.run();
        }
    }

    private void deliverNow(String outboxId, RealtimeEvent event, String json, String tableNumber, boolean forceManagerOnly) {
        boolean managerOnly = forceManagerOnly || isManagerOnlyEvent(event.type());
        if (properties.getCentrifugo().isEnabled()) {
            List<String> channels = resolveChannels(event.type(), tableNumber, managerOnly);
            if (publishToCentrifugoSync(channels, event)) {
                publishedOutboxIds.add(outboxId);
            }
        }
        List<LockedEmitter> dead = new ArrayList<>();
        for (LockedEmitter wrapped : sseEmitters) {
            if (!shouldReceiveEvent(wrapped.user(), managerOnly, tableNumber)) {
                continue;
            }
            wrapped.lock().lock();
            try {
                wrapped.emitter().send(SseEmitter.event().id(outboxId).name("state_event").data(json));
            } catch (Exception e) {
                dead.add(wrapped);
            } finally {
                wrapped.lock().unlock();
            }
        }
        if (!dead.isEmpty()) sseEmitters.removeAll(dead);
    }

    private boolean isManagerOnlyEvent(String eventType) {
        return eventType != null && (
                eventType.startsWith("CASH_") || eventType.startsWith("EXPENSE_")
                        || eventType.startsWith("SHIFT_") || eventType.startsWith("COUNTER_")
                        || eventType.startsWith("PROMO_") || eventType.startsWith("QUEUE_")
                        || eventType.startsWith("PAYMENT_RECONCILIATION")
        );
    }

    private boolean shouldReceiveEvent(AuthenticatedUser user, boolean managerOnly, String tableNumber) {
        if (user == null || user.role() == null) {
            // Fail closed: unauthenticated emitters receive no events
            return false;
        }
        StaffRole role = user.role();
        if (managerOnly) {
            return role == StaffRole.MANAGER || role == StaffRole.ADMIN;
        }
        if (role == StaffRole.CUSTOMER) {
            // Floor-wide non-manager broadcasts (e.g. MENU_86_UPDATED, VENUE_CLEAN_RESET) carry no tableNumber
            if (tableNumber == null || tableNumber.isBlank()) {
                return true;
            }
            return tableNumber.equalsIgnoreCase(user.tableNumber());
        }
        return true;
    }

    private List<String> resolveChannels(String eventType, String tableNumber, boolean forceManagerOnly) {
        boolean managerOnly = forceManagerOnly || isManagerOnlyEvent(eventType);
        List<String> channels = new ArrayList<>();
        channels.add("manager:all");
        if (!managerOnly) {
            channels.add("floor:all");
            channels.add("kitchen:all");
            if (tableNumber != null && !tableNumber.isBlank()) {
                channels.add("table:" + tableNumber);
            }
        }
        return channels;
    }

    @Scheduled(fixedDelay = 2000)
    public void flushPublishedAndPollOutbox() {
        List<String> ackIds = new ArrayList<>();
        String id;
        while (ackIds.size() < 200 && (id = publishedOutboxIds.poll()) != null) {
            ackIds.add(id);
        }
        if (!ackIds.isEmpty()) {
            List<OutboxEvent> acked = outboxRepo.findAllById(ackIds);
            Instant now = Instant.now();
            for (OutboxEvent ev : acked) {
                ev.setPublished(true);
                ev.setPublishedAt(now);
            }
            outboxRepo.saveAll(acked);
        }

        if (!properties.getCentrifugo().isEnabled()) return;
        // Filter retryCount < MAX_RETRIES in SQL so poison-pill events never starve the queue!
        List<OutboxEvent> pending = outboxRepo.findTop50ByPublishedFalseAndRetryCountLessThanOrderByCreatedAtAsc(MAX_RETRIES);
        Instant cutoff = Instant.now().minusSeconds(4);
        for (OutboxEvent evt : pending) {
            if (evt.getCreatedAt().isAfter(cutoff)) continue;
            try {
                RealtimeEvent parsed = objectMapper.readValue(evt.getPayloadJson(), RealtimeEvent.class);
                boolean outboxManagerOnly = "manager:all".equals(evt.getChannel()) || isManagerOnlyEvent(evt.getEventType());
                List<String> channels = resolveChannels(evt.getEventType(), evt.getTableNumber(), outboxManagerOnly);
                if (publishToCentrifugoSync(channels, parsed)) {
                    evt.setPublished(true);
                    evt.setPublishedAt(Instant.now());
                } else {
                    evt.setRetryCount(evt.getRetryCount() + 1);
                }
                outboxRepo.save(evt);
            } catch (Exception ex) {
                log.warn("Outbox event {} retry {} failed: {}", evt.getId(), evt.getRetryCount() + 1, ex.getMessage());
                evt.setRetryCount(evt.getRetryCount() + 1);
                outboxRepo.save(evt);
            }
        }
    }

    @Scheduled(fixedDelay = 3600000)
    @Transactional
    public void purgeOldPublishedOutbox() {
        try {
            outboxRepo.deletePublishedBefore(Instant.now().minus(7, ChronoUnit.DAYS));
        } catch (Exception ex) {
            log.warn("Outbox retention cleanup skipped: {}", ex.getMessage());
        }
    }

    @Scheduled(fixedDelay = 25000)
    public void sendSseKeepalive() {
        if (sseEmitters.isEmpty()) return;
        List<LockedEmitter> dead = new ArrayList<>();
        for (LockedEmitter wrapped : sseEmitters) {
            wrapped.lock().lock();
            try {
                wrapped.emitter().send(SseEmitter.event().comment("keepalive"));
            } catch (Exception e) {
                dead.add(wrapped);
            } finally {
                wrapped.lock().unlock();
            }
        }
        if (!dead.isEmpty()) sseEmitters.removeAll(dead);
    }

    public void broadcastManager(String type, Map<String, Object> payload) {
        broadcastInternal(type, null, null, payload, true);
    }

    private boolean publishToCentrifugoSync(List<String> channels, RealtimeEvent event) {
        try {
            Map<String, Object> reqBody = Map.of("channels", channels, "data", event);
            String body = objectMapper.writeValueAsString(reqBody);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(properties.getCentrifugo().getApiUrl() + "/broadcast"))
                    .timeout(Duration.ofSeconds(2))
                    .header("Content-Type", "application/json")
                    .header("X-API-Key", properties.getCentrifugo().getApiKey())
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            HttpResponse<Void> resp = httpClient.send(request, HttpResponse.BodyHandlers.discarding());
            return resp.statusCode() >= 200 && resp.statusCode() < 300;
        } catch (Exception e) {
            return false;
        }
    }

    @PreDestroy
    public void shutdown() {
        for (LockedEmitter wrapped : sseEmitters) {
            wrapped.lock().lock();
            try { wrapped.emitter().complete(); } catch (Exception ignored) {} finally { wrapped.lock().unlock(); }
        }
        sseEmitters.clear();
        dispatchExecutor.shutdownNow();
    }

    private String toJson(Object obj) {
        try { return objectMapper.writeValueAsString(obj); } catch (Exception e) { return "{}"; }
    }
}
