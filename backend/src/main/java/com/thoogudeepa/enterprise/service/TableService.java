package com.thoogudeepa.enterprise.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.thoogudeepa.enterprise.domain.entity.*;
import com.thoogudeepa.enterprise.domain.enums.*;
import com.thoogudeepa.enterprise.dto.TableDtos;
import com.thoogudeepa.enterprise.exception.BusinessException;
import com.thoogudeepa.enterprise.repository.*;
import com.thoogudeepa.enterprise.security.QrSignatureService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

@Service
public class TableService {

    private final DiningTableRepository tableRepo;
    private final TableSeatRepository seatRepo;
    private final DiningSessionRepository sessionRepo;
    private final OrderRepository orderRepo;
    private final KdsTicketRepository ticketRepo;
    private final OrderItemRepository itemRepo;
    private final SettlementSessionRepository settlementRepo;
    private final PaymentRepository paymentRepo;
    private final ServicePingRepository pingRepo;
    private final DeviceFingerprintCacheService fingerprintCache;
    private final RealtimeEventPublisher eventPublisher;
    private final ObjectMapper objectMapper;

    public TableService(DiningTableRepository tableRepo, TableSeatRepository seatRepo, DiningSessionRepository sessionRepo,
                        OrderRepository orderRepo, KdsTicketRepository ticketRepo,
                        OrderItemRepository itemRepo, SettlementSessionRepository settlementRepo, PaymentRepository paymentRepo, ServicePingRepository pingRepo, DeviceFingerprintCacheService fingerprintCache,
                        RealtimeEventPublisher eventPublisher, ObjectMapper objectMapper) {
        this.tableRepo = tableRepo;
        this.seatRepo = seatRepo;
        this.sessionRepo = sessionRepo;
        this.orderRepo = orderRepo;
        this.ticketRepo = ticketRepo;
        this.itemRepo = itemRepo;
        this.settlementRepo = settlementRepo;
        this.paymentRepo = paymentRepo;
        this.pingRepo = pingRepo;
        this.fingerprintCache = fingerprintCache;
        this.eventPublisher = eventPublisher;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public List<TableDtos.TableView> getAllTables() {
        List<DiningTable> tables = tableRepo.findAllByOrderByTableNumberAsc();
        Map<String, List<TableSeat>> seatsByTable = seatRepo.findAll().stream().collect(java.util.stream.Collectors.groupingBy(TableSeat::getTableNumber));
        List<TableDtos.TableView> views = new ArrayList<>(tables.size());
        for (DiningTable t : tables) {
            List<TableDtos.SeatView> seats = seatsByTable.getOrDefault(t.getTableNumber(), List.of()).stream()
                    .sorted(Comparator.comparingInt(TableSeat::getSeatNumber))
                    .map(s -> new TableDtos.SeatView(
                            s.getId(), s.getTableNumber(), s.getSeatNumber(),
                            s.getStatus().name(), s.getActiveOrderId(), s.getMergedGroupKey()
                    )).toList();
            views.add(new TableDtos.TableView(
                    t.getId(), t.getTableNumber(), t.getSection(), t.getCapacity(),
                    t.getStatus().name(), t.getGuestCount(), t.getCurrentBill(),
                    t.getServerName(), t.getKotCount(), t.getMergeGroupId(),
                    t.isMergeConfirmed(), parseRemovedChairs(t.getRemovedChairsJson()),
                    t.getSeatedTime() != null ? t.getSeatedTime().toString() : null,
                    seats
            ));
        }
        return views;
    }

    @Transactional
    public Map<String, Object> seatGuests(TableDtos.SeatGuestsRequest req) {
        String tableNum = QrSignatureService.normalizeTable(req.tableNumber());
        DiningTable table = tableRepo.findByTableNumberForUpdate(tableNum)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "TABLE_NOT_FOUND", "Table not found: " + tableNum));

        if (req.guestCount() > table.getCapacity() && table.getMergeGroupId() == null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "CAPACITY_EXCEEDED",
                    "Guest count (" + req.guestCount() + ") exceeds capacity (" + table.getCapacity() + ") of " + tableNum);
        }

        String captain = (req.serverName() != null && !req.serverName().isBlank()) ? req.serverName()
                : (req.captainName() != null && !req.captainName().isBlank()) ? req.captainName()
                : table.getServerName();

        table.setStatus(TableStatus.OCCUPIED);
        table.setGuestCount(req.guestCount());
        table.setServerName(captain);
        if (table.getSeatedTime() == null) {
            table.setSeatedTime(Instant.now());
        }
        tableRepo.save(table);

        // Mark first N seats occupied if currently vacant
        List<TableSeat> seats = seatRepo.findByTableNumberOrderBySeatNumberAsc(tableNum);
        int occupied = (int) seats.stream().filter(s -> s.getStatus() == SeatStatus.OCCUPIED).count();
        for (TableSeat seat : seats) {
            if (occupied < req.guestCount() && seat.getStatus() == SeatStatus.VACANT) {
                seat.setStatus(SeatStatus.OCCUPIED);
                seatRepo.save(seat);
                occupied++;
            }
        }

        eventPublisher.broadcastAll("TABLE_SEATED", tableNum, null, Map.of(
                "tableNumber", tableNum,
                "guestCount", req.guestCount(),
                "serverName", captain
        ));
        return Map.of(
                "success", true,
                "tableNumber", tableNum,
                "status", table.getStatus().name(),
                "guestCount", table.getGuestCount(),
                "serverName", captain,
                "seatedTime", table.getSeatedTime().toString()
        );
    }

    @Transactional
    public Map<String, Object> vacate(TableDtos.VacateRequest req) {
        String tableNum = QrSignatureService.normalizeTable(req.tableNumber());
        DiningTable table = tableRepo.findByTableNumberForUpdate(tableNum)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "TABLE_NOT_FOUND", "Table not found: " + tableNum));

        // Single chair vacate
        if (req.seatNumber() != null && req.seatNumber() > 0) {
            List<Order> unpaidSeatOrders = orderRepo.findByTableNumberAndSeatNumberAndStatus(tableNum, req.seatNumber(), OrderStatus.UNPAID);
            enforceVoidGuard(unpaidSeatOrders, req.voidReason(), req.compOrder());

            TableSeat seat = seatRepo.findByTableNumberAndSeatNumberForUpdate(tableNum, req.seatNumber())
                    .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "SEAT_NOT_FOUND", "Seat not found"));
            seat.setStatus(SeatStatus.VACANT);
            if (seat.getActiveSessionId() != null) {
                sessionRepo.findById(seat.getActiveSessionId()).ifPresent(sess -> {
                    sess.setStatus("CLOSED");
                    sess.setClosedAt(Instant.now());
                    sessionRepo.save(sess);
                });
            }
            seat.setActiveOrderId(null);
            fingerprintCache.evictSession(seat.getDeviceToken(), tableNum, req.seatNumber());
            settlementRepo.deleteById(tableNum + "-CHAIR-" + req.seatNumber());
            seat.setActiveSessionId(null);
            seat.setDeviceToken(null);
            seat.setMergedGroupKey(null);
            seatRepo.save(seat);

            completeTicketsForOrders(unpaidSeatOrders);

            List<Order> remaining = orderRepo.findByTableNumberAndStatus(tableNum, OrderStatus.UNPAID);
            BigDecimal remBill = remaining.stream().map(Order::getTotalAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
            table.setCurrentBill(remBill);
            boolean anyOccupied = !seatRepo.findByTableNumberAndStatus(tableNum, SeatStatus.OCCUPIED).isEmpty();
            if (!anyOccupied && remaining.isEmpty()) {
                resetTableToVacant(table);
            }
            tableRepo.save(table);

            eventPublisher.broadcastAll("CHAIR_CLEARED", tableNum, req.seatNumber(), Map.of(
                    "tableNumber", tableNum, "seatNumber", req.seatNumber(), "remainingBill", remBill
            ));
            return Map.of("success", true, "tableNumber", tableNum, "seatNumber", req.seatNumber(),
                    "status", table.getStatus().name(), "remainingBill", remBill);
        }

        // Full table (or merged table group) vacate
        List<DiningTable> targets = (table.getMergeGroupId() != null)
                ? tableRepo.findByMergeGroupIdForUpdate(table.getMergeGroupId())
                : List.of(table);

        for (DiningTable target : targets) {
            List<Order> unpaid = orderRepo.findByTableNumberAndStatus(target.getTableNumber(), OrderStatus.UNPAID);
            enforceVoidGuard(unpaid, req.voidReason(), req.compOrder());
            completeTicketsForOrders(unpaid);

            List<TableSeat> seats = seatRepo.findByTableNumberOrderBySeatNumberAsc(target.getTableNumber());
            for (TableSeat s : seats) {
                s.setStatus(SeatStatus.VACANT);
                if (s.getActiveSessionId() != null) {
                    sessionRepo.findById(s.getActiveSessionId()).ifPresent(sess -> {
                        sess.setStatus("CLOSED");
                        sess.setClosedAt(Instant.now());
                        sessionRepo.save(sess);
                    });
                }
                s.setActiveOrderId(null);
                fingerprintCache.evictSession(s.getDeviceToken(), target.getTableNumber(), s.getSeatNumber());
                s.setActiveSessionId(null);
                s.setDeviceToken(null);
                s.setMergedGroupKey(null);
            }
            seatRepo.saveAll(seats);
            settlementRepo.deleteByTableNumber(target.getTableNumber());
            resetTableToVacant(target);
            tableRepo.save(target);
        }

        eventPublisher.broadcastAll("TABLE_VACATED", tableNum, null, Map.of(
                "tableNumber", tableNum,
                "vacatedTables", targets.stream().map(DiningTable::getTableNumber).toList()
        ));
        return Map.of("success", true, "tableNumber", tableNum, "status", "VACANT");
    }

    @Transactional
    public Map<String, Object> mergeTables(TableDtos.MergeTablesRequest req) {
        String primaryNum = QrSignatureService.normalizeTable(req.primaryTableNumber());
        String groupId = "GRP-" + primaryNum + "-" + UUID.randomUUID().toString().substring(0, 4).toUpperCase();
        List<String> allNums = new ArrayList<>();
        allNums.add(primaryNum);
        for (String p : req.peerTableNumbers()) {
            String norm = QrSignatureService.normalizeTable(p);
            if (!allNums.contains(norm)) allNums.add(norm);
        }
        Collections.sort(allNums);
        for (String num : allNums) {
            DiningTable tbl = tableRepo.findByTableNumberForUpdate(num)
                    .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "TABLE_NOT_FOUND", "Table not found: " + num));
            tbl.setMergeGroupId(groupId);
            tbl.setMergeConfirmed(req.confirm());
            if (tbl.getStatus() == TableStatus.VACANT) {
                tbl.setStatus(TableStatus.OCCUPIED);
            }
            tableRepo.save(tbl);
        }
        eventPublisher.broadcastAll("TABLES_MERGED", primaryNum, null, Map.of("mergeGroupId", groupId, "tables", allNums));
        return Map.of("success", true, "mergeGroupId", groupId, "tables", allNums);
    }

    @Transactional
    public Map<String, Object> unmergeTable(TableDtos.UnmergeTableRequest req) {
        String tableNum = QrSignatureService.normalizeTable(req.tableNumber());
        DiningTable table = tableRepo.findByTableNumberForUpdate(tableNum)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "TABLE_NOT_FOUND", "Table not found"));
        String groupId = table.getMergeGroupId();
        if (groupId == null) {
            return Map.of("success", true, "message", "Table is not merged");
        }
        List<DiningTable> peers = tableRepo.findByMergeGroupId(groupId);
        // Preserve all existing orders & active items — NEVER wipe activeItems!
        if (peers.size() <= 2) {
            for (DiningTable p : peers) {
                p.setMergeGroupId(null);
                p.setMergeConfirmed(false);
                tableRepo.save(p);
            }
        } else {
            table.setMergeGroupId(null);
            table.setMergeConfirmed(false);
            tableRepo.save(table);
        }
        eventPublisher.broadcastAll("TABLES_UNMERGED", tableNum, null, Map.of("tableNumber", tableNum));
        return Map.of("success", true, "tableNumber", tableNum);
    }

    @Transactional
    public Map<String, Object> mergeChairs(TableDtos.MergeChairsRequest req) {
        String tableNum = QrSignatureService.normalizeTable(req.tableNumber());
        List<Integer> sorted = req.seatNumbers().stream().distinct().sorted().toList();
        if (sorted.size() < 2) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_CHAIR_MERGE", "Select at least 2 chairs to merge");
        }
        String groupKey = "CHAIRS-" + String.join("-", sorted.stream().map(String::valueOf).toList());
        for (int s : sorted) {
            TableSeat seat = seatRepo.findByTableNumberAndSeatNumberForUpdate(tableNum, s)
                    .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "SEAT_NOT_FOUND", "Seat " + s + " not found"));
            seat.setMergedGroupKey(groupKey);
            seatRepo.save(seat);
        }
        eventPublisher.broadcastAll("CHAIRS_MERGED", tableNum, sorted.get(0), Map.of("tableNumber", tableNum, "groupKey", groupKey, "seats", sorted));
        return Map.of("success", true, "tableNumber", tableNum, "groupKey", groupKey, "seats", sorted);
    }

    private void enforceVoidGuard(List<Order> unpaidOrders, String voidReason, boolean compOrder) {
        if (unpaidOrders.isEmpty()) return;
        if (voidReason == null || voidReason.isBlank()) {
            throw new BusinessException(HttpStatus.CONFLICT, "UNPAID_ORDERS_EXIST",
                    "Cannot vacate table/seat with unpaid orders without a void/comp reason.");
        }
        OrderStatus targetStatus = compOrder ? OrderStatus.COMP : OrderStatus.VOID;
        for (Order o : unpaidOrders) {
            o.setStatus(targetStatus);
            o.setVoidReason(voidReason.trim());
        }
        orderRepo.saveAll(unpaidOrders);
    }

    private void completeTicketsForOrders(List<Order> orders) {
        for (Order o : orders) {
            List<KdsTicket> tickets = ticketRepo.findByOrderId(o.getId());
            for (KdsTicket tk : tickets) tk.setStatus(TicketStatus.COMPLETED);
            ticketRepo.saveAll(tickets);
            List<OrderItem> oItems = itemRepo.findByOrderIdOrderByCreatedAtAsc(o.getId());
            for (OrderItem oi : oItems) oi.setStage(ItemStage.SERVED);
            itemRepo.saveAll(oItems);
            List<Payment> pendingPays = paymentRepo.findByOrderIdInAndStatus(List.of(o.getId()), PaymentStatus.PENDING);
            for (Payment pp : pendingPays) pp.setStatus(PaymentStatus.FAILED);
            paymentRepo.saveAll(pendingPays);
        }
    }

    private void resetTableToVacant(DiningTable t) {
        t.setStatus(TableStatus.VACANT);
        t.setGuestCount(0);
        t.setCurrentBill(BigDecimal.ZERO);
        t.setKotCount(0);
        t.setSeatedTime(null);
        t.setMergeGroupId(null);
        t.setMergeConfirmed(false);
        t.setRemovedChairsJson("[]");
    }

    private List<Integer> parseRemovedChairs(String json) {
        try { return objectMapper.readValue(json, new TypeReference<>() {}); } catch (Exception e) { return List.of(); }
    }
}
