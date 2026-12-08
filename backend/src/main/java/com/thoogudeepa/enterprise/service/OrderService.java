package com.thoogudeepa.enterprise.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.thoogudeepa.enterprise.domain.entity.*;
import com.thoogudeepa.enterprise.domain.enums.*;
import com.thoogudeepa.enterprise.dto.OrderDtos;
import com.thoogudeepa.enterprise.exception.BusinessException;
import com.thoogudeepa.enterprise.repository.*;
import com.thoogudeepa.enterprise.security.AuthenticatedUser;
import com.thoogudeepa.enterprise.security.QrSignatureService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.*;

@Service
public class OrderService {

    private static final BigDecimal HALF_GST_RATE = new BigDecimal("0.025");

    private final DiningTableRepository tableRepo;
    private final TableSeatRepository seatRepo;
    private final DiningSessionRepository sessionRepo;
    private final MenuItemRepository menuRepo;
    private final OrderRepository orderRepo;
    private final KdsTicketRepository ticketRepo;
    private final OrderItemRepository orderItemRepo;
    private final PromoOfferRepository promoRepo;
    private final RealtimeEventPublisher eventPublisher;
    private final ObjectMapper objectMapper;

    public OrderService(DiningTableRepository tableRepo, TableSeatRepository seatRepo, DiningSessionRepository sessionRepo,
                        MenuItemRepository menuRepo, OrderRepository orderRepo,
                        KdsTicketRepository ticketRepo, OrderItemRepository orderItemRepo,
                        PromoOfferRepository promoRepo, RealtimeEventPublisher eventPublisher,
                        ObjectMapper objectMapper) {
        this.tableRepo = tableRepo;
        this.seatRepo = seatRepo;
        this.sessionRepo = sessionRepo;
        this.menuRepo = menuRepo;
        this.orderRepo = orderRepo;
        this.ticketRepo = ticketRepo;
        this.orderItemRepo = orderItemRepo;
        this.promoRepo = promoRepo;
        this.eventPublisher = eventPublisher;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public OrderDtos.OrderResponse createOrder(OrderDtos.CreateOrderRequest req) {
        // 1. Persisted idempotency deduplication
        if (req.idempotencyKey() != null && !req.idempotencyKey().isBlank()) {
            Optional<Order> existing = orderRepo.findByIdempotencyKey(req.idempotencyKey().trim());
            if (existing.isPresent()) {
                Order prev = existing.get();
                if (req.sessionId() != null && prev.getSessionId() != null && !Objects.equals(req.sessionId(), prev.getSessionId())) {
                    throw new BusinessException(HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_COLLISION", "Idempotency key already belongs to another session");
                }
                return toOrderResponse(prev, true);
            }
        }

        String tableNumber = QrSignatureService.normalizeTable(req.tableNumber());
        int seatNumber = req.seatNumber() != null ? req.seatNumber() : 1;

        // 2. Acquire pessimistic locks on table & seat (prevents lost updates & double occupancy)
        DiningTable table = tableRepo.findByTableNumberForUpdate(tableNumber)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "TABLE_NOT_FOUND", "Table not found: " + tableNumber));

        if (seatNumber < 1 || seatNumber > table.getCapacity()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_SEAT",
                    "Seat " + seatNumber + " exceeds capacity (" + table.getCapacity() + ") for " + tableNumber);
        }

        TableSeat seat = seatRepo.findByTableNumberAndSeatNumberForUpdate(tableNumber, seatNumber)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "SEAT_NOT_FOUND", "Seat not found"));

        OrderSource source = parseSource(req.source());
        if (source == OrderSource.CUSTOMER
                && seat.getStatus() == SeatStatus.OCCUPIED
                && seat.getDeviceToken() != null
                && (req.deviceToken() == null || !seat.getDeviceToken().equals(req.deviceToken()))) {
            throw new BusinessException(HttpStatus.CONFLICT, "SEAT_OCCUPIED_BY_OTHER",
                    "Seat " + seatNumber + " at " + tableNumber + " is currently occupied by another diner.");
        }

        // 3. Server-side canonical pricing, add-ons pricing, and 86-stock validation
        String orderId = "ORD-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        String ticketId = "KOT-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();

        List<OrderItem> lineItems = buildValidatedItems(orderId, ticketId, tableNumber, seatNumber, req.items());
        BigDecimal subtotal = lineItems.stream()
                .map(OrderItem::getLineTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal discount = computePromoDiscount(req.promoCode(), subtotal);
        BigDecimal taxable = subtotal.subtract(discount).max(BigDecimal.ZERO);
        BigDecimal tax = taxable.multiply(new BigDecimal("0.05")).setScale(0, RoundingMode.HALF_UP);
        BigDecimal cgst = tax.divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_UP);
        BigDecimal sgst = tax.subtract(cgst);
        BigDecimal total = taxable.add(tax);

        // Resolve or create strict DiningSession for this table+seat+device
        String effectiveDevice = (req.deviceToken() != null && !req.deviceToken().isBlank()) ? req.deviceToken() : "STAFF-" + tableNumber + "-S" + seatNumber;
        DiningSession diningSession = null;
        if (req.sessionId() != null && !req.sessionId().isBlank()) {
            diningSession = sessionRepo.findById(req.sessionId())
                    .filter(s -> "ACTIVE".equals(s.getStatus())
                            && tableNumber.equals(s.getTableNumber())
                            && seatNumber == s.getSeatNumber())
                    .orElse(null);
        }
        if (diningSession == null) {
            diningSession = sessionRepo.findFirstByTableNumberAndSeatNumberAndStatusOrderByCreatedAtDesc(tableNumber, seatNumber, "ACTIVE")
                    .orElseGet(() -> {
                        DiningSession ns = new DiningSession();
                        ns.setId("SES-" + UUID.randomUUID().toString().substring(0, 10).toUpperCase());
                        ns.setTableNumber(tableNumber);
                        ns.setSeatNumber(seatNumber);
                        ns.setDeviceToken(effectiveDevice);
                        ns.setGuestName(req.guestName() != null && !req.guestName().isBlank() ? req.guestName().trim() : "Guest");
                        ns.setStatus("ACTIVE");
                        ns.setBatchCounter(0);
                        return ns;
                    });
        }
        int nextBatch = diningSession.getBatchCounter() + 1;
        diningSession.setBatchCounter(nextBatch);
        if (req.guestName() != null && !req.guestName().isBlank()) {
            diningSession.setGuestName(req.guestName().trim());
        }
        sessionRepo.save(diningSession);
        seat.setActiveSessionId(diningSession.getId());

        Order order = new Order();
        order.setSessionId(diningSession.getId());
        order.setBatchNumber(nextBatch);
        order.setId(orderId);
        order.setIdempotencyKey(req.idempotencyKey() != null && !req.idempotencyKey().isBlank() ? req.idempotencyKey().trim() : null);
        order.setTableNumber(tableNumber);
        order.setSeatNumber(seatNumber);
        order.setGuestName(req.guestName() != null && !req.guestName().isBlank() ? req.guestName().trim() : "Guest");
        order.setGuestCount(req.guestCount() != null ? req.guestCount() : 1);
        order.setSubtotal(subtotal);
        order.setDiscountAmount(discount);
        order.setPromoCode(discount.compareTo(BigDecimal.ZERO) > 0 ? req.promoCode().toUpperCase() : null);
        order.setCgstAmount(cgst);
        order.setSgstAmount(sgst);
        order.setTaxAmount(tax);
        order.setTotalAmount(total);
        order.setStatus(OrderStatus.UNPAID);
        order.setSource(source);
        order.setDeviceToken(req.deviceToken());
        orderRepo.save(order);

        KdsTicket ticket = new KdsTicket();
        ticket.setId(ticketId);
        ticket.setOrderId(orderId);
        ticket.setSessionId(diningSession.getId());
        ticket.setBatchNumber(nextBatch);
        ticket.setTableNumber(tableNumber);
        ticket.setSeatNumber(seatNumber);
        ticket.setServerName(req.serverName() != null && !req.serverName().isBlank() ? req.serverName() : table.getServerName());
        ticket.setStatus(TicketStatus.NEW);
        ticket.setSource(source);
        ticketRepo.save(ticket);

        for (OrderItem li : lineItems) { li.setSessionId(diningSession.getId()); li.setBatchNumber(nextBatch); }
        orderItemRepo.saveAll(lineItems);

        // 4. Update Seat & Table totals atomically
        seat.setStatus(SeatStatus.OCCUPIED);
        seat.setActiveOrderId(orderId);
        if (req.deviceToken() != null && !req.deviceToken().isBlank()) {
            seat.setDeviceToken(req.deviceToken());
        }
        seatRepo.save(seat);

        recalculateTableSummary(table);
        if (table.getSeatedTime() == null) {
            table.setSeatedTime(Instant.now());
        }
        table.setKotCount(table.getKotCount() + 1);
        tableRepo.save(table);

        OrderDtos.OrderResponse response = toOrderResponse(order, false);
        eventPublisher.broadcastAll("ORDER_PLACED", tableNumber, seatNumber, Map.of(
                "orderId", orderId,
                "ticketId", ticketId,
                "tableNumber", tableNumber,
                "seatNumber", seatNumber,
                "totalAmount", total, "sessionId", diningSession.getId(), "batchNumber", nextBatch
        ));
        return response;
    }

    @Transactional
    public OrderDtos.OrderResponse addItemsToOrder(String orderId, OrderDtos.AddItemsRequest req, AuthenticatedUser caller) {
        Order initialOrder = orderRepo.findById(orderId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Order not found: " + orderId));
        DiningTable table = tableRepo.findByTableNumberForUpdate(initialOrder.getTableNumber())
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "TABLE_NOT_FOUND", "Table not found"));
        Order order = orderRepo.findById(orderId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Order not found: " + orderId));
        if (caller != null && !caller.isStaff()) {
            if (order.getSessionId() == null || !Objects.equals(caller.sessionId(), order.getSessionId())) {
                throw new BusinessException(HttpStatus.FORBIDDEN, "ORDER_ACCESS_DENIED", "You can only add items to your own active dining session");
            }
        }
        if (order.getStatus() != OrderStatus.UNPAID) {
            throw new BusinessException(HttpStatus.CONFLICT, "ORDER_NOT_MODIFIABLE",
                    "Cannot add items to order in status " + order.getStatus());
        }

        String ticketId = "KOT-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        List<OrderItem> newItems = buildValidatedItems(orderId, ticketId, order.getTableNumber(), order.getSeatNumber(), req.items());

        KdsTicket ticket = new KdsTicket();
        ticket.setId(ticketId);
        ticket.setOrderId(orderId);
        ticket.setSessionId(order.getSessionId());
        ticket.setBatchNumber(order.getBatchNumber());
        ticket.setTableNumber(order.getTableNumber());
        ticket.setSeatNumber(order.getSeatNumber());
        ticket.setServerName(req.serverName() != null && !req.serverName().isBlank() ? req.serverName() : table.getServerName());
        ticket.setStatus(TicketStatus.NEW);
        ticket.setSource(parseSource(req.source()));
        ticketRepo.save(ticket);

        orderItemRepo.saveAll(newItems);

        List<OrderItem> allItems = orderItemRepo.findByOrderIdOrderByCreatedAtAsc(orderId);
        BigDecimal subtotal = allItems.stream().map(OrderItem::getLineTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal taxable = subtotal.subtract(order.getDiscountAmount()).max(BigDecimal.ZERO);
        BigDecimal tax = taxable.multiply(new BigDecimal("0.05")).setScale(0, RoundingMode.HALF_UP);
        BigDecimal cgst = tax.divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_UP);
        BigDecimal sgst = tax.subtract(cgst);
        order.setSubtotal(subtotal);
        order.setCgstAmount(cgst);
        order.setSgstAmount(sgst);
        order.setTaxAmount(tax);
        order.setTotalAmount(taxable.add(tax).add(order.getTipAmount()));
        orderRepo.save(order);

        recalculateTableSummary(table);
        table.setKotCount(table.getKotCount() + 1);
        tableRepo.save(table);

        eventPublisher.broadcastAll("ORDER_ITEMS_ADDED", order.getTableNumber(), order.getSeatNumber(), Map.of(
                "orderId", orderId,
                "ticketId", ticketId,
                "addedCount", newItems.size()
        ));
        return toOrderResponse(order, false);
    }

    public List<Order> getActiveOrders(String tableNumber) {
        if (tableNumber != null && !tableNumber.isBlank()) {
            return orderRepo.findByTableNumberAndStatus(QrSignatureService.normalizeTable(tableNumber), OrderStatus.UNPAID);
        }
        return orderRepo.findByStatusOrderByCreatedAtDesc(OrderStatus.UNPAID);
    }

    public void recalculateTableSummary(DiningTable table) {
        List<Order> unpaidOrders = orderRepo.findByTableNumberAndStatus(table.getTableNumber(), OrderStatus.UNPAID);
        BigDecimal totalUnpaid = unpaidOrders.stream()
                .map(Order::getTotalAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        table.setCurrentBill(totalUnpaid);

        long occupiedSeats = seatRepo.findByTableNumberAndStatus(table.getTableNumber(), SeatStatus.OCCUPIED).size();
        if (!unpaidOrders.isEmpty() || occupiedSeats > 0) {
            if (table.getStatus() == TableStatus.VACANT) {
                table.setStatus(TableStatus.OCCUPIED);
            }
            table.setGuestCount((int) Math.max(table.getGuestCount(), Math.max(1, occupiedSeats)));
        }
    }

    private List<OrderItem> buildValidatedItems(String orderId, String ticketId, String tableNumber, int defaultSeat,
                                                List<OrderDtos.OrderItemInput> inputs) {
        List<OrderItem> result = new ArrayList<>();
        for (OrderDtos.OrderItemInput input : inputs) {
            MenuItem menuItem = resolveMenuItem(input.menuItemId(), input.name());
            if (menuItem.is86()) {
                throw new BusinessException(HttpStatus.CONFLICT, "ITEM_OUT_OF_STOCK",
                        menuItem.getName() + " is currently marked 86 (Out of Stock) by the kitchen.");
            }
            BigDecimal addOnsPrice = computeAddOnsPrice(menuItem, input.addOns());
            BigDecimal effectiveUnit = menuItem.getPrice().add(addOnsPrice);
            BigDecimal lineTotal = effectiveUnit.multiply(BigDecimal.valueOf(input.quantity()));
            int itemSeat = input.seatNumber() != null && input.seatNumber() > 0 ? input.seatNumber() : defaultSeat;

            OrderItem item = new OrderItem();
            item.setId("ITM-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
            item.setOrderId(orderId);
            item.setTicketId(ticketId);
            item.setMenuItemId(menuItem.getId());
            item.setTableNumber(tableNumber);
            item.setSeatNumber(itemSeat);
            item.setOriginalSeatNumber(itemSeat);
            item.setName(menuItem.getName());
            item.setQuantity(input.quantity());
            item.setUnitPrice(menuItem.getPrice());
            item.setAddOnsTotal(addOnsPrice);
            item.setLineTotal(lineTotal);
            item.setStage(ItemStage.PLACED);
            item.setPrepMode(menuItem.getPrepMode());
            item.setSelectedOption(input.selectedOption());
            item.setAddOnsJson(toJson(input.addOns() != null ? input.addOns() : List.of()));
            item.setNotes(input.notes());
            result.add(item);
        }
        return result;
    }

    private MenuItem resolveMenuItem(String menuItemId, String name) {
        if (menuItemId != null && !menuItemId.isBlank()) {
            Optional<MenuItem> byId = menuRepo.findById(menuItemId);
            if (byId.isPresent()) return byId.get();
        }
        if (name != null && !name.isBlank()) {
            String cleanName = name.replaceAll("\\s*\\[Seat\\s*\\d+\\]", "").trim();
            Optional<MenuItem> byName = menuRepo.findByNameIgnoreCase(cleanName);
            if (byName.isPresent()) return byName.get();
        }
        throw new BusinessException(HttpStatus.BAD_REQUEST, "UNKNOWN_MENU_ITEM",
                "Menu item not found in canonical catalog: " + (name != null ? name : menuItemId));
    }

    private BigDecimal computeAddOnsPrice(MenuItem menuItem, List<String> selectedAddOns) {
        if (selectedAddOns == null || selectedAddOns.isEmpty() || menuItem.getOptionsGroup2Json() == null) {
            return BigDecimal.ZERO;
        }
        BigDecimal sum = BigDecimal.ZERO;
        try {
            JsonNode root = objectMapper.readTree(menuItem.getOptionsGroup2Json());
            JsonNode addOnsNode = root.path("addOns");
            if (addOnsNode.isArray()) {
                for (String reqAddOn : selectedAddOns) {
                    for (JsonNode node : addOnsNode) {
                        if (reqAddOn.equalsIgnoreCase(node.path("name").asText())) {
                            JsonNode ep = node.path("extraPrice"); sum = sum.add(ep.isNumber() ? ep.decimalValue() : BigDecimal.ZERO);
                        }
                    }
                }
            }
        } catch (Exception ignored) {}
        return sum;
    }

    private BigDecimal computePromoDiscount(String promoCode, BigDecimal subtotal) {
        if (promoCode == null || promoCode.isBlank()) return BigDecimal.ZERO;
        return promoRepo.findByCodeIgnoreCase(promoCode.trim())
                .filter(PromoOffer::isActive)
                .filter(p -> subtotal.compareTo(p.getMinOrderAmount()) >= 0)
                .map(p -> {
                    p.setUsageCount(p.getUsageCount() + 1);
                    promoRepo.save(p);
                    if ("PERCENT".equalsIgnoreCase(p.getDiscountType())) {
                        return subtotal.multiply(p.getDiscountValue())
                                .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP);
                    }
                    return p.getDiscountValue().min(subtotal);
                })
                .orElse(BigDecimal.ZERO);
    }

    private OrderSource parseSource(String src) {
        if (src == null || src.isBlank()) return OrderSource.CUSTOMER;
        try {
            return OrderSource.valueOf(src.trim().toUpperCase().replace("-", "_"));
        } catch (Exception e) {
            return OrderSource.CUSTOMER;
        }
    }

    public OrderDtos.OrderResponse toOrderResponse(Order order, boolean idempotent) {
        List<OrderItem> items = orderItemRepo.findByOrderIdOrderByCreatedAtAsc(order.getId());
        String latestTicketId = items.isEmpty() ? null : items.get(items.size() - 1).getTicketId();
        return new OrderDtos.OrderResponse(
                true, order.getId(), latestTicketId, order.getTableNumber(), order.getSeatNumber(),
                order.getSubtotal(), order.getDiscountAmount(), order.getCgstAmount(), order.getSgstAmount(),
                order.getTaxAmount(), order.getTotalAmount(), items.size(), idempotent,
                items.stream().map(this::toItemView).toList()
        );
    }

    public OrderDtos.OrderItemView toItemView(OrderItem it) {
        return new OrderDtos.OrderItemView(
                it.getId(), it.getOrderId(), it.getTicketId(), it.getMenuItemId(),
                it.getTableNumber(), it.getSeatNumber(), it.getName(), it.getQuantity(),
                it.getUnitPrice(), it.getAddOnsTotal(), it.getLineTotal(),
                it.getStage().name(), it.getPrepMode(), it.getSelectedOption(),
                fromJsonList(it.getAddOnsJson()), it.getNotes()
        );
    }

    private String toJson(Object obj) {
        try { return objectMapper.writeValueAsString(obj); } catch (Exception e) { return "[]"; }
    }

    private List<String> fromJsonList(String json) {
        try { return objectMapper.readValue(json, new TypeReference<>() {}); } catch (Exception e) { return List.of(); }
    }
}
