package com.thoogudeepa.enterprise.service;

import com.thoogudeepa.enterprise.domain.entity.ServicePing;
import com.thoogudeepa.enterprise.domain.enums.PingStatus;
import com.thoogudeepa.enterprise.domain.enums.PingType;
import com.thoogudeepa.enterprise.exception.BusinessException;
import com.thoogudeepa.enterprise.repository.ServicePingRepository;
import com.thoogudeepa.enterprise.security.QrSignatureService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

@Service
public class PingService {

    private final ServicePingRepository pingRepo;
    private final RealtimeEventPublisher eventPublisher;

    public PingService(ServicePingRepository pingRepo, RealtimeEventPublisher eventPublisher) {
        this.pingRepo = pingRepo;
        this.eventPublisher = eventPublisher;
    }

    public List<ServicePing> getPendingPings() {
        return pingRepo.findByStatusOrderByCreatedAtDesc(PingStatus.PENDING);
    }

    public List<ServicePing> getPendingPingsForTable(String rawTable) {
        if (rawTable == null || rawTable.isBlank()) return List.of();
        return pingRepo.findByTableNumberAndStatus(QrSignatureService.normalizeTable(rawTable), PingStatus.PENDING);
    }

    @Transactional
    public ServicePing createPing(String rawTable, Integer seatNumber, String rawType, String guestName, String message) {
        String tableNum = QrSignatureService.normalizeTable(rawTable);
        int seat = (seatNumber != null && seatNumber > 0) ? seatNumber : 1;
        PingType type = parseType(rawType);

        ServicePing ping = new ServicePing();
        ping.setId("PNG-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        ping.setTableNumber(tableNum);
        ping.setSeatNumber(seat);
        ping.setType(type);
        ping.setGuestName(guestName != null && !guestName.isBlank() ? guestName.trim() : "Guest");
        ping.setMessage(message);
        ping.setStatus(PingStatus.PENDING);
        ServicePing saved = pingRepo.save(ping);

        eventPublisher.broadcastAll("PING_CREATED", tableNum, seat, Map.of(
                "pingId", saved.getId(), "type", saved.getType().name(), "message", saved.getMessage() != null ? saved.getMessage() : ""
        ));
        return saved;
    }

    @Transactional
    public ServicePing resolvePing(String pingId) {
        ServicePing ping = pingRepo.findById(pingId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "PING_NOT_FOUND", "Ping not found: " + pingId));
        ping.setStatus(PingStatus.RESOLVED);
        ping.setResolvedAt(Instant.now());
        ServicePing saved = pingRepo.save(ping);

        eventPublisher.broadcastAll("PING_RESOLVED", saved.getTableNumber(), saved.getSeatNumber(), Map.of("pingId", saved.getId()));
        return saved;
    }

    private PingType parseType(String raw) {
        if (raw == null || raw.isBlank()) return PingType.GENERAL;
        String clean = raw.trim().toUpperCase().replace(" ", "_");
        try { return PingType.valueOf(clean); } catch (Exception e) { return PingType.GENERAL; }
    }
}
