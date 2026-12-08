package com.thoogudeepa.enterprise.service;

import com.thoogudeepa.enterprise.domain.entity.*;
import com.thoogudeepa.enterprise.domain.enums.*;
import com.thoogudeepa.enterprise.dto.OrderDtos;
import com.thoogudeepa.enterprise.exception.BusinessException;
import com.thoogudeepa.enterprise.repository.*;
import com.thoogudeepa.enterprise.security.AuthenticatedUser;
import com.thoogudeepa.enterprise.security.JwtService;
import com.thoogudeepa.enterprise.security.QrSignatureService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.util.*;

@Service
public class SessionService {

    private final DiningTableRepository tableRepo;
    private final TableSeatRepository seatRepo;
    private final DiningSessionRepository sessionRepo;
    private final OrderRepository orderRepo;
    private final OrderItemRepository itemRepo;
    private final KdsTicketRepository ticketRepo;
    private final QrSignatureService qrSignatureService;
    private final JwtService jwtService;
    private final OrderService orderService;
    private final DeviceFingerprintCacheService fingerprintCache;
    private final RealtimeEventPublisher eventPublisher;

    public SessionService(DiningTableRepository tableRepo, TableSeatRepository seatRepo,
                          DiningSessionRepository sessionRepo, OrderRepository orderRepo,
                          OrderItemRepository itemRepo, KdsTicketRepository ticketRepo,
                          QrSignatureService qrSignatureService, JwtService jwtService,
                          OrderService orderService, DeviceFingerprintCacheService fingerprintCache, RealtimeEventPublisher eventPublisher) {
        this.tableRepo = tableRepo;
        this.seatRepo = seatRepo;
        this.sessionRepo = sessionRepo;
        this.orderRepo = orderRepo;
        this.itemRepo = itemRepo;
        this.ticketRepo = ticketRepo;
        this.qrSignatureService = qrSignatureService;
        this.jwtService = jwtService;
        this.orderService = orderService;
        this.fingerprintCache = fingerprintCache;
        this.eventPublisher = eventPublisher;
    }

    /**
     * Verifies QR signature, enforces strict 1-device-per-seat lock, creates a unique DiningSession
     * (`sessionId`) on first QR scan, and returns ALL order batches strictly belonging to that sessionId.
     */
    @Transactional
    public Map<String, Object> verifySession(String rawTable, Integer rawSeat, String deviceToken, String sig) {
        String tableNum = QrSignatureService.normalizeTable(rawTable);
        int seatNum = (rawSeat != null && rawSeat > 0) ? rawSeat : 1;

        DiningTable table = tableRepo.findByTableNumber(tableNum)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "TABLE_NOT_FOUND", "Table not found: " + tableNum));

        if (seatNum > table.getCapacity()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_SEAT",
                    "Seat " + seatNum + " exceeds capacity for " + tableNum);
        }

        if (!qrSignatureService.verify(tableNum, seatNum, sig)) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "SIGNATURE_REQUIRED",
                    "Invalid or missing table QR signature.");
        }

        TableSeat seat = seatRepo.findByTableNumberAndSeatNumberForUpdate(tableNum, seatNum)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "SEAT_NOT_FOUND", "Seat not found"));

        Optional<DiningSession> existingSeatSession = sessionRepo
                .findFirstByTableNumberAndSeatNumberAndStatusOrderByCreatedAtDesc(tableNum, seatNum, "ACTIVE");

        boolean hasDevice = deviceToken != null && !deviceToken.isBlank();
        if (hasDevice) {
            Optional<DiningSession> existingForDevice = fingerprintCache.getActiveSessionByDevice(deviceToken)
                    .flatMap(cached -> sessionRepo.findById(cached.sessionId()))
                    .filter(s -> "ACTIVE".equals(s.getStatus()))
                    .or(() -> sessionRepo.findFirstByDeviceTokenAndStatusOrderByCreatedAtDesc(deviceToken, "ACTIVE"));
            if (existingForDevice.isPresent()) {
                DiningSession prev = existingForDevice.get();
                if (!prev.getTableNumber().equals(tableNum) || prev.getSeatNumber() != seatNum) {
                    List<Order> prevOrders = orderRepo.findBySessionIdAndStatus(prev.getId(), OrderStatus.UNPAID);
                    BigDecimal prevTotal = prevOrders.stream().map(Order::getTotalAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
                    Map<String, Object> elsewhere = new LinkedHashMap<>();
                    elsewhere.put("active", true);
                    elsewhere.put("hasActiveOrderElsewhere", true);
                    elsewhere.put("sessionId", prev.getId());
                    elsewhere.put("sessionToken", jwtService.generateCustomerSessionToken(deviceToken, prev.getId(), prev.getTableNumber(), prev.getSeatNumber()));
                    elsewhere.put("tableNumber", tableNum);
                    elsewhere.put("seatNumber", seatNum);
                    elsewhere.put("existingOrder", Map.of(
                            "id", prevOrders.isEmpty() ? prev.getId() : prevOrders.get(0).getId(),
                            "sessionId", prev.getId(),
                            "tableNumber", prev.getTableNumber(),
                            "seatNumber", prev.getSeatNumber(),
                            "total", prevTotal
                    ));
                    return elsewhere;
                }
            }
        }

        // Strict 1-device-per-seat lock: block second device scanning the same occupied seat!
        if (existingSeatSession.isPresent()
                && (!hasDevice || !existingSeatSession.get().getDeviceToken().equals(deviceToken))) {
            List<Integer> vacantSeats = seatRepo.findByTableNumberAndStatus(tableNum, SeatStatus.VACANT)
                    .stream().map(TableSeat::getSeatNumber).sorted().toList();
            Map<String, Object> conflict = new LinkedHashMap<>();
            conflict.put("active", true);
            conflict.put("status", "OCCUPIED");
            conflict.put("tableNumber", tableNum);
            conflict.put("seatNumber", seatNum);
            conflict.put("signatureVerified", true);
            conflict.put("isOccupiedByOtherDevice", true);
            conflict.put("vacantSeats", vacantSeats);
            return conflict;
        }

        // Reuse existing ACTIVE session for this same device OR create a brand-new unique sessionId!
        DiningSession activeSession = existingSeatSession.orElseGet(() -> {
            if (!hasDevice) return null;
            DiningSession created = new DiningSession();
            created.setId("SES-" + UUID.randomUUID().toString().substring(0, 10).toUpperCase());
            created.setTableNumber(tableNum);
            created.setSeatNumber(seatNum);
            created.setDeviceToken(deviceToken);
            created.setStatus("ACTIVE");
            created.setBatchCounter(0);
            sessionRepo.save(created);
            seat.setActiveSessionId(created.getId());
            seat.setDeviceToken(deviceToken);
            seatRepo.save(seat);
            fingerprintCache.cacheActiveSession(deviceToken, created.getId(), tableNum, seatNum);
            return created;
        });

        String sessionId = activeSession != null ? activeSession.getId() : null;
        List<Order> sessionOrders = sessionId != null
                ? orderRepo.findBySessionIdAndStatus(sessionId, OrderStatus.UNPAID)
                : List.of();
        List<OrderItem> sessionItems = sessionId != null
                ? itemRepo.findBySessionIdOrderByBatchNumberAscCreatedAtAsc(sessionId)
                : List.of();

        // Filter out items from already-paid/voided orders just in case
        Set<String> unpaidOrderIds = new HashSet<>();
        for (Order o : sessionOrders) unpaidOrderIds.add(o.getId());
        List<OrderDtos.OrderItemView> activeItemViews = sessionItems.stream()
                .filter(it -> unpaidOrderIds.contains(it.getOrderId()))
                .map(orderService::toItemView)
                .toList();

        BigDecimal totalAmount = sessionOrders.stream().map(Order::getTotalAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal subtotal = sessionOrders.stream().map(Order::getSubtotal).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal taxAmount = sessionOrders.stream().map(Order::getTaxAmount).reduce(BigDecimal.ZERO, BigDecimal::add);

        Map<String, Object> activeOrderPayload = null;
        if (!sessionOrders.isEmpty()) {
            activeOrderPayload = new LinkedHashMap<>();
            activeOrderPayload.put("sessionId", sessionId);
            activeOrderPayload.put("orderId", sessionOrders.get(sessionOrders.size() - 1).getId());
            activeOrderPayload.put("batchCount", sessionOrders.size());
            activeOrderPayload.put("subtotal", subtotal);
            activeOrderPayload.put("taxAmount", taxAmount);
            activeOrderPayload.put("totalAmount", totalAmount);
            activeOrderPayload.put("items", activeItemViews);
        }

        List<Integer> vacantSeats = seatRepo.findByTableNumberAndStatus(tableNum, SeatStatus.VACANT)
                .stream().map(TableSeat::getSeatNumber).sorted().toList();

        String sessionJwt = (hasDevice && sessionId != null)
                ? jwtService.generateCustomerSessionToken(deviceToken, sessionId, tableNum, seatNum)
                : null;

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("active", !sessionOrders.isEmpty() || seat.getStatus() == SeatStatus.OCCUPIED);
        res.put("status", seat.getStatus().name());
        res.put("tableStatus", table.getStatus().name());
        res.put("sessionId", sessionId);
        res.put("guestName", activeSession != null ? activeSession.getGuestName() : "Guest");
        res.put("tableNumber", tableNum);
        res.put("seatNumber", seatNum);
        res.put("signatureVerified", true);
        res.put("isOccupiedByOtherDevice", false);
        res.put("vacantSeats", vacantSeats);
        res.put("sessionToken", sessionJwt);
        res.put("activeOrder", activeOrderPayload);
        return res;
    }

    @Transactional
    public Map<String, Object> transferSeat(AuthenticatedUser caller, String deviceToken, String orderId, String toRawTable, int toSeat) {
        Order order = orderRepo.findById(orderId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Order not found"));
        if (caller != null && !caller.isStaff()) {
            if (order.getSessionId() == null || !Objects.equals(caller.sessionId(), order.getSessionId())) {
                throw new BusinessException(HttpStatus.FORBIDDEN, "TRANSFER_DENIED", "You can only transfer your own active dining session");
            }
        }
        if (order.getStatus() != OrderStatus.UNPAID) {
            throw new BusinessException(HttpStatus.CONFLICT, "ORDER_CLOSED", "Only active unpaid orders can be transferred");
        }
        String fromTableNum = order.getTableNumber();
        int fromSeatNum = order.getSeatNumber();
        String toTableNum = QrSignatureService.normalizeTable(toRawTable);

        // Canonical lock hierarchy: DiningTable (sorted) -> TableSeat (sorted) -> Order
        // Matches PaymentService/TableService so concurrent transfer & settlement never deadlock
        if (fromTableNum.equals(toTableNum)) {
            tableRepo.findByTableNumberForUpdate(fromTableNum);
        } else if (fromTableNum.compareTo(toTableNum) < 0) {
            tableRepo.findByTableNumberForUpdate(fromTableNum);
            tableRepo.findByTableNumberForUpdate(toTableNum);
        } else {
            tableRepo.findByTableNumberForUpdate(toTableNum);
            tableRepo.findByTableNumberForUpdate(fromTableNum);
        }

        // Re-check order status after acquiring table lock to prevent TOCTOU race with concurrent payment
        order = orderRepo.findById(orderId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Order not found"));
        if (order.getStatus() != OrderStatus.UNPAID) {
            throw new BusinessException(HttpStatus.CONFLICT, "ORDER_CLOSED", "Only active unpaid orders can be transferred");
        }

        String fromKey = fromTableNum + "#" + String.format("%03d", fromSeatNum);
        String toKey = toTableNum + "#" + String.format("%03d", toSeat);
        Optional<TableSeat> srcSeatOpt;
        TableSeat targetSeat;
        if (fromKey.compareTo(toKey) < 0) {
            srcSeatOpt = seatRepo.findByTableNumberAndSeatNumberForUpdate(fromTableNum, fromSeatNum);
            targetSeat = seatRepo.findByTableNumberAndSeatNumberForUpdate(toTableNum, toSeat)
                    .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "TARGET_SEAT_NOT_FOUND", "Target seat not found"));
        } else {
            targetSeat = seatRepo.findByTableNumberAndSeatNumberForUpdate(toTableNum, toSeat)
                    .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "TARGET_SEAT_NOT_FOUND", "Target seat not found"));
            srcSeatOpt = seatRepo.findByTableNumberAndSeatNumberForUpdate(fromTableNum, fromSeatNum);
        }
        if (targetSeat.getStatus() != SeatStatus.VACANT) {
            throw new BusinessException(HttpStatus.CONFLICT, "TARGET_SEAT_OCCUPIED", "Target seat is already occupied");
        }

        srcSeatOpt.ifPresent(srcSeat -> {
            srcSeat.setStatus(SeatStatus.VACANT);
            srcSeat.setActiveOrderId(null);
            srcSeat.setActiveSessionId(null);
            srcSeat.setDeviceToken(null);
            seatRepo.save(srcSeat);
        });

        if (order.getSessionId() != null) {
            sessionRepo.findById(order.getSessionId()).ifPresent(sess -> {
                sess.setTableNumber(toTableNum);
                sess.setSeatNumber(toSeat);
                sessionRepo.save(sess);
            });
        }

        targetSeat.setStatus(SeatStatus.OCCUPIED);
        targetSeat.setActiveOrderId(order.getId());
        targetSeat.setActiveSessionId(order.getSessionId());
        targetSeat.setDeviceToken(order.getDeviceToken());
        seatRepo.save(targetSeat);

        order.setTableNumber(toTableNum);
        order.setSeatNumber(toSeat);
        orderRepo.save(order);

        List<OrderItem> items = itemRepo.findByOrderIdOrderByCreatedAtAsc(orderId);
        for (OrderItem it : items) {
            it.setTableNumber(toTableNum);
            it.setSeatNumber(toSeat);
        }
        itemRepo.saveAll(items);

        List<KdsTicket> tickets = ticketRepo.findByOrderId(orderId);
        for (KdsTicket tk : tickets) {
            tk.setTableNumber(toTableNum);
            tk.setSeatNumber(toSeat);
        }
        ticketRepo.saveAll(tickets);

        eventPublisher.broadcastAll("TABLE_TRANSFERRED", toTableNum, toSeat, Map.of(
                "orderId", orderId, "sessionId", order.getSessionId() != null ? order.getSessionId() : "",
                "fromTable", fromTableNum, "fromSeat", fromSeatNum, "toTable", toTableNum, "toSeat", toSeat
        ));
        String effectiveDev = order.getDeviceToken() != null ? order.getDeviceToken() : (deviceToken != null ? deviceToken : "guest");
        String transferredSessionId = order.getSessionId();
        String refreshedToken = jwtService.generateCustomerSessionToken(effectiveDev, transferredSessionId, toTableNum, toSeat);
        String oldCustomerTokenId = (caller != null && !caller.isStaff()) ? caller.tokenId() : null;

        Runnable postCommitSync = () -> {
            if (oldCustomerTokenId != null && !oldCustomerTokenId.isBlank()) {
                fingerprintCache.revokeTokenId(oldCustomerTokenId);
            }
            fingerprintCache.evictSession(effectiveDev, fromTableNum, fromSeatNum);
            if (transferredSessionId != null && !transferredSessionId.isBlank()) {
                fingerprintCache.cacheActiveSession(effectiveDev, transferredSessionId, toTableNum, toSeat);
            }
        };
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    postCommitSync.run();
                }
            });
        } else {
            postCommitSync.run();
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("success", true);
        out.put("orderId", orderId);
        out.put("newTable", toTableNum);
        out.put("newSeat", toSeat);
        out.put("sessionId", order.getSessionId());
        out.put("sessionToken", refreshedToken);
        return out;
    }

    public Map<String, Object> generateAllSignatures() {
        List<DiningTable> tables = tableRepo.findAllByOrderByTableNumberAsc();
        Map<String, Map<Integer, String>> signatures = new LinkedHashMap<>();
        for (DiningTable t : tables) {
            Map<Integer, String> seatSigs = new LinkedHashMap<>();
            for (int s = 1; s <= t.getCapacity(); s++) {
                seatSigs.put(s, qrSignatureService.sign(t.getTableNumber(), s));
            }
            signatures.put(t.getTableNumber(), seatSigs);
        }
        return Map.of("success", true, "count", tables.size(), "signatures", signatures);
    }
}
