package com.thoogudeepa.enterprise.service;

import com.thoogudeepa.enterprise.domain.entity.KdsTicket;
import com.thoogudeepa.enterprise.domain.entity.Order;
import com.thoogudeepa.enterprise.domain.entity.OrderItem;
import com.thoogudeepa.enterprise.domain.enums.ItemStage;
import com.thoogudeepa.enterprise.domain.enums.OrderStatus;
import com.thoogudeepa.enterprise.domain.enums.TicketStatus;
import com.thoogudeepa.enterprise.dto.KdsDtos;
import com.thoogudeepa.enterprise.dto.OrderDtos;
import com.thoogudeepa.enterprise.exception.BusinessException;
import com.thoogudeepa.enterprise.security.QrSignatureService;
import com.thoogudeepa.enterprise.repository.KdsTicketRepository;
import com.thoogudeepa.enterprise.repository.OrderRepository;
import com.thoogudeepa.enterprise.repository.OrderItemRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class KdsService {

    private final KdsTicketRepository ticketRepo;
    private final OrderRepository orderRepo;
    private final OrderItemRepository itemRepo;
    private final OrderService orderService;
    private final RealtimeEventPublisher eventPublisher;

    public KdsService(KdsTicketRepository ticketRepo, OrderRepository orderRepo, OrderItemRepository itemRepo,
                      OrderService orderService, RealtimeEventPublisher eventPublisher) {
        this.ticketRepo = ticketRepo;
        this.orderRepo = orderRepo;
        this.itemRepo = itemRepo;
        this.orderService = orderService;
        this.eventPublisher = eventPublisher;
    }

    @Transactional(readOnly = true)
    public List<KdsDtos.KdsTicketView> getActiveTickets(String tableNumber) {
        List<Order> unpaidOrders = (tableNumber != null && !tableNumber.isBlank())
                ? orderRepo.findByTableNumberAndStatus(QrSignatureService.normalizeTable(tableNumber), OrderStatus.UNPAID)
                : orderRepo.findByStatusOrderByCreatedAtDesc(OrderStatus.UNPAID);
        if (unpaidOrders.isEmpty()) return List.of();
        List<String> unpaidOrderIds = unpaidOrders.stream().map(Order::getId).toList();
        List<KdsTicket> tickets = ticketRepo.findByOrderIdInOrderByCreatedAtAsc(unpaidOrderIds);

        if (tickets.isEmpty()) return List.of();
        List<String> ids = tickets.stream().map(KdsTicket::getId).toList();
        Map<String, List<OrderItem>> itemsByTicket = itemRepo.findByTicketIdInOrderByCreatedAtAsc(ids)
                .stream().collect(Collectors.groupingBy(OrderItem::getTicketId));

        Instant now = Instant.now();
        return tickets.stream().map(tk -> {
            List<OrderDtos.OrderItemView> itemViews = itemsByTicket.getOrDefault(tk.getId(), List.of())
                    .stream().map(orderService::toItemView).toList();
            long elapsed = Math.max(0, Duration.between(tk.getCreatedAt(), now).toMinutes());
            return new KdsDtos.KdsTicketView(
                    tk.getId(), tk.getOrderId(), tk.getTableNumber(), tk.getSeatNumber(),
                    tk.getServerName(), tk.getStatus().name(), tk.getSource().name(),
                    elapsed, tk.getCreatedAt().toString(), itemViews
            );
        }).toList();
    }

    @Transactional
    public Map<String, Object> bumpItem(KdsDtos.BumpItemRequest req) {
        if ("ALL".equalsIgnoreCase(req.itemId())) {
            if (req.ticketId() == null || req.ticketId().isBlank()) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "TICKET_ID_REQUIRED", "ticketId is required when itemId=ALL");
            }
            KdsTicket ticket = ticketRepo.findById(req.ticketId())
                    .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "TICKET_NOT_FOUND", "Ticket not found"));
            ItemStage target = req.stage() != null ? parseStage(req.stage()) : ItemStage.SERVED;
            List<OrderItem> items = itemRepo.findByTicketIdOrderByCreatedAtAsc(ticket.getId());
            for (OrderItem item : items) {
                // Never regress an already SERVED item
                if (item.getStage() != ItemStage.SERVED || target == ItemStage.SERVED) {
                    item.setStage(target);
                }
            }
            itemRepo.saveAll(items);
            TicketStatus newStatus = recomputeTicketStatus(ticket, items);
            ticketRepo.save(ticket);

            String eventType = target == ItemStage.SERVED ? "ITEMS_SERVED" : "KDS_TICKET_UPDATED";
            eventPublisher.broadcastAll(eventType, ticket.getTableNumber(), ticket.getSeatNumber(), Map.of(
                    "ticketId", ticket.getId(),
                    "stage", target.name(),
                    "ticketStatus", newStatus.name()
            ));
            return Map.of("success", true, "itemId", "ALL", "stage", target.name(), "ticketStatus", newStatus.name());
        }

        OrderItem item = itemRepo.findById(req.itemId())
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ITEM_NOT_FOUND", "Order item not found: " + req.itemId()));
        ItemStage prev = item.getStage();
        ItemStage next = req.stage() != null ? parseStage(req.stage()) : nextStage(prev);
        if (prev == ItemStage.SERVED && next != ItemStage.SERVED) { throw new BusinessException(HttpStatus.CONFLICT, "ALREADY_SERVED", "Cannot regress an already SERVED item"); }
        item.setStage(next);
        itemRepo.save(item);

        KdsTicket ticket = ticketRepo.findById(item.getTicketId())
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "TICKET_NOT_FOUND", "Ticket not found"));
        List<OrderItem> ticketItems = itemRepo.findByTicketIdOrderByCreatedAtAsc(ticket.getId());
        TicketStatus newTicketStatus = recomputeTicketStatus(ticket, ticketItems);
        ticketRepo.save(ticket);

        // Emit distinct event types so PREP/PLATED never falsely triggers ITEMS_SERVED on peer clients
        String eventType = (next == ItemStage.SERVED) ? "ITEMS_SERVED" : "KDS_ITEM_UPDATED";
        eventPublisher.broadcastAll(eventType, ticket.getTableNumber(), item.getSeatNumber(), Map.of(
                "itemId", item.getId(),
                "ticketId", ticket.getId(),
                "previousStage", prev.name(),
                "stage", next.name(),
                "ticketStatus", newTicketStatus.name()
        ));

        return Map.of(
                "success", true,
                "itemId", item.getId(),
                "previousStage", prev.name(),
                "stage", next.name(),
                "ticketStatus", newTicketStatus.name()
        );
    }

    @Transactional
    public Map<String, Object> bumpItemsBatch(KdsDtos.BatchBumpItemsRequest req) {
        ItemStage target = parseStage(req.stage());
        List<OrderItem> items = itemRepo.findAllById(req.itemIds());
        Set<String> affectedTicketIds = new HashSet<>();
        int changedCount = 0;
        for (OrderItem item : items) {
            if (item.getStage() != ItemStage.SERVED || target == ItemStage.SERVED) {
                item.setStage(target);
                affectedTicketIds.add(item.getTicketId());
                changedCount++;
            }
        }
        itemRepo.saveAll(items);

        for (String tid : affectedTicketIds) {
            ticketRepo.findById(tid).ifPresent(tk -> {
                List<OrderItem> tkItems = itemRepo.findByTicketIdOrderByCreatedAtAsc(tid);
                recomputeTicketStatus(tk, tkItems);
                ticketRepo.save(tk);
                String eventType = (target == ItemStage.SERVED) ? "ITEMS_SERVED" : "KDS_TICKET_UPDATED";
                eventPublisher.broadcastAll(eventType, tk.getTableNumber(), tk.getSeatNumber(), Map.of(
                        "ticketId", tk.getId(),
                        "stage", target.name(),
                        "ticketStatus", tk.getStatus().name()
                ));
            });
        }
        return Map.of("success", true, "updatedCount", changedCount, "stage", target.name());
    }

    @Transactional
    public Map<String, Object> bumpTableTicket(KdsDtos.BumpTableRequest req) {
        KdsTicket ticket = ticketRepo.findById(req.ticketId())
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "TICKET_NOT_FOUND", "Ticket not found"));
        TicketStatus prevStatus = ticket.getStatus();
        TicketStatus targetStatus = req.status() != null ? TicketStatus.valueOf(req.status().toUpperCase()) : TicketStatus.READY;
        if (prevStatus == TicketStatus.COMPLETED && targetStatus != TicketStatus.COMPLETED) {
            throw new BusinessException(HttpStatus.CONFLICT, "TICKET_ALREADY_COMPLETED", "Completed KDS tickets cannot be reopened");
        }
        ItemStage targetItemStage = switch (targetStatus) {
            case NEW -> ItemStage.PLACED;
            case PREP -> ItemStage.PREP;
            case READY -> ItemStage.PLATED;
            case COMPLETED -> ItemStage.SERVED;
        };

        // Only update items belonging to THIS ticket (not other supplementary tickets), and NEVER regress SERVED items!
        List<OrderItem> items = itemRepo.findByTicketIdOrderByCreatedAtAsc(ticket.getId());
        int updated = 0;
        for (OrderItem item : items) {
            if (item.getStage() != ItemStage.SERVED || targetItemStage == ItemStage.SERVED) {
                item.setStage(targetItemStage);
                updated++;
            }
        }
        itemRepo.saveAll(items);
        recomputeTicketStatus(ticket, items);
        ticketRepo.save(ticket);

        eventPublisher.broadcastAll("KDS_TICKET_UPDATED", ticket.getTableNumber(), ticket.getSeatNumber(), Map.of(
                "ticketId", ticket.getId(),
                "previousStatus", prevStatus.name(),
                "status", ticket.getStatus().name(),
                "updatedItemCount", updated
        ));
        return Map.of(
                "success", true,
                "ticketId", ticket.getId(),
                "previousStatus", prevStatus.name(),
                "status", ticket.getStatus().name(),
                "itemStage", targetItemStage.name(),
                "updatedItemCount", updated
        );
    }

    private TicketStatus recomputeTicketStatus(KdsTicket ticket, List<OrderItem> items) {
        if (items.isEmpty()) {
            ticket.setStatus(TicketStatus.COMPLETED);
            return TicketStatus.COMPLETED;
        }
        boolean allServed = items.stream().allMatch(i -> i.getStage() == ItemStage.SERVED);
        boolean allPlatedOrServed = items.stream().allMatch(i -> i.getStage() == ItemStage.PLATED || i.getStage() == ItemStage.SERVED);
        boolean anyPrepOrHigher = items.stream().anyMatch(i -> i.getStage() != ItemStage.PLACED && i.getStage() != ItemStage.RECEIVED);

        TicketStatus computed = allServed ? TicketStatus.COMPLETED
                : allPlatedOrServed ? TicketStatus.READY
                : anyPrepOrHigher ? TicketStatus.PREP
                : TicketStatus.NEW;
        ticket.setStatus(computed);
        return computed;
    }

    private ItemStage nextStage(ItemStage current) {
        return switch (current) {
            case PLACED, RECEIVED -> ItemStage.PREP;
            case PREP -> ItemStage.PLATED;
            case PLATED, SERVED -> ItemStage.SERVED;
        };
    }

    private ItemStage parseStage(String raw) {
        return switch (raw.trim().toUpperCase()) {
            case "PLACED" -> ItemStage.PLACED;
            case "RECEIVED" -> ItemStage.RECEIVED;
            case "PREP", "PREPARING", "COOKING" -> ItemStage.PREP;
            case "PLATED", "READY" -> ItemStage.PLATED;
            case "SERVED" -> ItemStage.SERVED;
            default -> throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_STAGE", "Unknown stage: " + raw);
        };
    }
}
