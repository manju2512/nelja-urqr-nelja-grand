package com.thoogudeepa.enterprise.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.thoogudeepa.enterprise.config.AppProperties;
import com.thoogudeepa.enterprise.domain.entity.*;
import com.thoogudeepa.enterprise.domain.enums.*;
import com.thoogudeepa.enterprise.dto.PaymentDtos;
import com.thoogudeepa.enterprise.exception.BusinessException;
import com.thoogudeepa.enterprise.repository.*;
import com.thoogudeepa.enterprise.security.AuthenticatedUser;
import com.thoogudeepa.enterprise.security.QrSignatureService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;

@Service
public class PaymentService {

    private static final BigDecimal HALF_GST_RATE = new BigDecimal("0.025");

    private final AppProperties properties;
    private final OrderRepository orderRepo;
    private final PaymentRepository paymentRepo;
    private final DiningTableRepository tableRepo;
    private final TableSeatRepository seatRepo;
    private final DiningSessionRepository sessionRepo;
    private final KdsTicketRepository ticketRepo;
    private final OrderItemRepository itemRepo;
    private final ServicePingRepository pingRepo;
    private final StaffMemberRepository staffRepo;
    private final ShiftRecordRepository shiftRepo;
    private final DoubleEntryLedgerService ledgerService;
    private final DeviceFingerprintCacheService fingerprintCache;
    private final RealtimeEventPublisher eventPublisher;
    private final ObjectMapper objectMapper;

    public PaymentService(AppProperties properties, OrderRepository orderRepo,
                          PaymentRepository paymentRepo, DiningTableRepository tableRepo,
                          TableSeatRepository seatRepo, DiningSessionRepository sessionRepo,
                          KdsTicketRepository ticketRepo, OrderItemRepository itemRepo,
                          ServicePingRepository pingRepo, StaffMemberRepository staffRepo,
                          ShiftRecordRepository shiftRepo, DoubleEntryLedgerService ledgerService,
                          DeviceFingerprintCacheService fingerprintCache,
                          RealtimeEventPublisher eventPublisher, ObjectMapper objectMapper) {
        this.properties = properties;
        this.orderRepo = orderRepo;
        this.paymentRepo = paymentRepo;
        this.tableRepo = tableRepo;
        this.seatRepo = seatRepo;
        this.sessionRepo = sessionRepo;
        this.ticketRepo = ticketRepo;
        this.itemRepo = itemRepo;
        this.pingRepo = pingRepo;
        this.staffRepo = staffRepo;
        this.shiftRepo = shiftRepo;
        this.ledgerService = ledgerService;
        this.fingerprintCache = fingerprintCache;
        this.eventPublisher = eventPublisher;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public PaymentDtos.InitiatePaymentResponse initiatePayment(PaymentDtos.InitiatePaymentRequest req, AuthenticatedUser caller) {
        Order primaryOrder = orderRepo.findById(req.orderId())
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Order not found: " + req.orderId()));

        if (caller != null && !caller.isStaff() && primaryOrder.getSessionId() != null
                && !Objects.equals(caller.sessionId(), primaryOrder.getSessionId())) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "SESSION_MISMATCH", "Cannot initiate payment for another diner's order");
        }
        if (primaryOrder.getStatus() != OrderStatus.UNPAID) {
            throw new BusinessException(HttpStatus.CONFLICT, "ORDER_NOT_UNPAID", "Order is already " + primaryOrder.getStatus());
        }

        // Lock table first (canonical lock order)
        tableRepo.findByTableNumberForUpdate(primaryOrder.getTableNumber());

        // Aggregate ALL unpaid batches belonging to this DiningSession!
        List<Order> sessionOrders = primaryOrder.getSessionId() != null
                ? orderRepo.findBySessionIdAndStatus(primaryOrder.getSessionId(), OrderStatus.UNPAID)
                : List.of(primaryOrder);
        if (sessionOrders.isEmpty()) {
            throw new BusinessException(HttpStatus.CONFLICT, "ORDER_ALREADY_PAID", "Session is already settled");
        }

        BigDecimal tip = (req.tipAmount() != null && req.tipAmount().compareTo(BigDecimal.ZERO) >= 0)
                ? req.tipAmount() : BigDecimal.ZERO;

        // Compute payable without mutating Order rows prior to confirmed payment!
        BigDecimal baseOrdersTotal = sumOrdersBaseTotal(sessionOrders);
        BigDecimal payable = baseOrdersTotal.add(tip);

        // Cancel stale local PENDING payments for this order before creating a fresh intent
        for (Payment stale : paymentRepo.findByOrderIdAndStatus(primaryOrder.getId(), PaymentStatus.PENDING)) {
            if (stale.getRazorpayOrderId() == null) {
                stale.setStatus(PaymentStatus.FAILED);
                paymentRepo.save(stale);
            }
        }

        String paymentId = "PAY-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        String txnRef = "TXN-" + UUID.randomUUID().toString().substring(0, 10).toUpperCase();
        String rzpOrderId = createRazorpayOrderIfConfigured(payable, txnRef, primaryOrder.getTableNumber());

        Payment payment = new Payment();
        payment.setId(paymentId);
        payment.setOrderId(primaryOrder.getId());
        payment.setSessionId(primaryOrder.getSessionId());
        payment.setTableNumber(primaryOrder.getTableNumber());
        payment.setSeatNumber(primaryOrder.getSeatNumber());
        payment.setAmount(payable);
        payment.setTipAmount(tip);
        payment.setDiscountAmount(sessionOrders.stream().map(Order::getDiscountAmount).reduce(BigDecimal.ZERO, BigDecimal::add));
        payment.setPaymentMethod(parseMethod(req.paymentMethod()));
        payment.setGatewayRef(txnRef);
        payment.setRazorpayOrderId(rzpOrderId);
        payment.setStatus(PaymentStatus.PENDING);
        paymentRepo.save(payment);

        String vpa = properties.getPayment().getMerchantVpa();
        String merchantName = properties.getPayment().getMerchantName();
        String note = properties.getPayment().getMerchantName() + " " + primaryOrder.getTableNumber() + " S" + primaryOrder.getSeatNumber();
        String upiUri = String.format("upi://pay?pa=%s&pn=%s&tr=%s&tn=%s&am=%s&cu=INR",
                enc(vpa), enc(merchantName), enc(txnRef), enc(note), payable.toPlainString());

        String qrDataUrl = generateQrBase64(upiUri);
        Map<String, String> intents = Map.of(
                "gpay", upiUri.replace("upi://", "tez://upi/"),
                "phonepe", upiUri.replace("upi://", "phonepe://"),
                "paytm", upiUri.replace("upi://", "paytmmp://")
        );

        return new PaymentDtos.InitiatePaymentResponse(
                true, paymentId, txnRef, primaryOrder.getId(), primaryOrder.getTableNumber(), primaryOrder.getSeatNumber(),
                payable, vpa, merchantName, upiUri, qrDataUrl, intents,
                rzpOrderId, properties.getPayment().getRazorpayKeyId(),
                payment.getStatus().name(), properties.getPayment().isDemoPaymentEnabled()
        );
    }

    @Transactional
    public PaymentDtos.PaymentVerificationResponse verifyPayment(PaymentDtos.VerifyPaymentRequest req, AuthenticatedUser caller) {
        Payment unresolved = resolvePayment(req.paymentId(), req.razorpayOrderId(), req.txnRef(), req.orderId());
        // Canonical lock order: DiningTable first, then Payment FOR UPDATE
        tableRepo.findByTableNumberForUpdate(unresolved.getTableNumber());
        Payment payment = paymentRepo.findByIdForUpdate(unresolved.getId())
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "PAYMENT_NOT_FOUND", "Payment not found"));

        if (caller != null && !caller.isStaff()) {
            if (payment.getSessionId() != null && !Objects.equals(caller.sessionId(), payment.getSessionId())) {
                throw new BusinessException(HttpStatus.FORBIDDEN, "PAYMENT_ACCESS_DENIED", "You can only verify payments for your own dining session");
            }
        }
        if (payment.getStatus() == PaymentStatus.CONFIRMED) {
            return toVerificationResponse(payment, true);
        }

        if (req.razorpaySignature() != null && !req.razorpaySignature().isBlank()) {
            String secret = properties.getPayment().getRazorpayKeySecret();
            if (secret == null || secret.isBlank()) {
                throw new BusinessException(HttpStatus.INTERNAL_SERVER_ERROR, "RAZORPAY_NOT_CONFIGURED", "Razorpay secret not configured");
            }
            // Prevent cross-order signature replay!
            if (payment.getRazorpayOrderId() == null || !payment.getRazorpayOrderId().equals(req.razorpayOrderId())) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "ORDER_ID_MISMATCH", "Razorpay order ID does not match payment");
            }
            if (paymentRepo.findByRazorpayPaymentId(req.razorpayPaymentId()).isPresent()) {
                throw new BusinessException(HttpStatus.CONFLICT, "DUPLICATE_PAYMENT_ID", "Razorpay payment ID already used");
            }
            String payload = req.razorpayOrderId() + "|" + req.razorpayPaymentId();
            if (!verifyHmacConstantTime(payload, req.razorpaySignature(), secret)) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_SIGNATURE", "Invalid Razorpay signature");
            }
            payment.setRazorpayPaymentId(req.razorpayPaymentId());
            payment.setBankUtr(req.razorpayPaymentId());
        } else if (req.demoConfirm()) {
            if (!properties.getPayment().isDemoPaymentEnabled()) {
                throw new BusinessException(HttpStatus.FORBIDDEN, "DEMO_MODE_DISABLED", "Demo payment confirmation is disabled in production");
            }
            payment.setBankUtr("DEMO-UTR-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        } else {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VERIFICATION_REQUIRED", "Valid Razorpay signature or staff confirmation required");
        }

        List<Order> settledOrders = resolveCoveredUnpaidOrders(payment);
        finalizeConfirmedPayment(payment, settledOrders, false, null);
        return toVerificationResponse(payment, true);
    }

    @Transactional
    public Map<String, Object> handleRazorpayWebhook(String rawBody, String signatureHeader) {
        String webhookSecret = properties.getPayment().getRazorpayWebhookSecret();
        if (webhookSecret == null || webhookSecret.isBlank()) {
            throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "WEBHOOK_SECRET_MISSING", "Razorpay webhook secret not configured");
        }
        if (signatureHeader == null || signatureHeader.isBlank() || !verifyHmacConstantTime(rawBody, signatureHeader, webhookSecret)) {
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "INVALID_WEBHOOK_SIGNATURE", "Invalid Razorpay webhook signature");
        }

        try {
            JsonNode root = objectMapper.readTree(rawBody);
            String event = root.path("event").asText("");
            if ("payment.captured".equals(event) || "order.paid".equals(event)) {
                JsonNode entity = root.path("payload").path("payment").path("entity");
                String rzpOrderId = entity.path("order_id").asText("");
                String rzpPaymentId = entity.path("id").asText("");
                long capturedPaise = entity.path("amount").asLong(0);
                String currency = entity.path("currency").asText("INR");

                Optional<Payment> opt = paymentRepo.findByRazorpayOrderId(rzpOrderId);
                if (opt.isPresent() && "INR".equalsIgnoreCase(currency)) {
                    Payment p = opt.get();
                    tableRepo.findByTableNumberForUpdate(p.getTableNumber());
                    Payment locked = paymentRepo.findByIdForUpdate(p.getId()).orElse(p);
                    if (locked.getStatus() != PaymentStatus.CONFIRMED && locked.getStatus() != PaymentStatus.NEEDS_RECONCILIATION) {
                        long expectedPaise = locked.getAmount().multiply(BigDecimal.valueOf(100)).setScale(0, RoundingMode.HALF_UP).longValue();
                        if (capturedPaise >= expectedPaise) {
                            locked.setRazorpayPaymentId(rzpPaymentId);
                            locked.setBankUtr(rzpPaymentId);
                            try {
                                List<Order> unpaid = resolveCoveredUnpaidOrders(locked);
                                finalizeConfirmedPayment(locked, unpaid, false, null);
                            } catch (BusinessException be) {
                                if ("BILL_CHANGED".equals(be.getCode())) {
                                    // Money is already captured at Razorpay; persist NEEDS_RECONCILIATION (NOT CONFIRMED) so orders/ledger/sales remain accurate while alerting managers
                                    locked.setStatus(PaymentStatus.NEEDS_RECONCILIATION);
                                    locked.setConfirmedAt(Instant.now());
                                    paymentRepo.save(locked);
                                    eventPublisher.broadcastManager("PAYMENT_RECONCILIATION_REQUIRED", Map.of(
                                            "paymentId", locked.getId(),
                                            "orderId", locked.getOrderId(),
                                            "tableNumber", locked.getTableNumber(),
                                            "capturedAmount", locked.getAmount(),
                                            "bankUtr", rzpPaymentId,
                                            "reason", be.getMessage()
                                    ));
                                } else {
                                    throw be;
                                }
                            }
                        }
                    }
                }
            }
        } catch (JsonProcessingException e) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_WEBHOOK_PAYLOAD", "Malformed Razorpay webhook JSON");
        }
        return Map.of("status", "ok", "received", true);
    }

    /**
     * Ensures payment base amount (amount - tip) fully covers the unpaid order(s) being settled.
     * Prevents underpayment when items are appended to an active order or session after payment initiation.
     */
    private List<Order> resolveCoveredUnpaidOrders(Payment payment) {
        List<Order> sessionUnpaid = payment.getSessionId() != null
                ? orderRepo.findBySessionIdAndStatus(payment.getSessionId(), OrderStatus.UNPAID)
                : orderRepo.findById(payment.getOrderId()).filter(o -> o.getStatus() == OrderStatus.UNPAID).map(List::of).orElse(List.of());
        if (sessionUnpaid.isEmpty()) {
            throw new BusinessException(HttpStatus.CONFLICT, "NO_UNPAID_ORDERS", "Associated order(s) are already closed or voided");
        }

        BigDecimal paidBase = payment.getAmount().subtract(payment.getTipAmount() != null ? payment.getTipAmount() : BigDecimal.ZERO).max(BigDecimal.ZERO);
        BigDecimal tolerance = BigDecimal.ONE;
        BigDecimal sessionTotal = sumOrdersBaseTotal(sessionUnpaid);

        if (paidBase.add(tolerance).compareTo(sessionTotal) >= 0) {
            return sessionUnpaid;
        }

        // Check if narrowing to primaryOrder alone is still fully covered (e.g., separate follow-up batch added later)
        List<Order> primaryOnly = orderRepo.findById(payment.getOrderId())
                .filter(o -> o.getStatus() == OrderStatus.UNPAID)
                .map(List::of)
                .orElse(List.of());
        if (!primaryOnly.isEmpty()) {
            BigDecimal primaryTotal = sumOrdersBaseTotal(primaryOnly);
            if (paidBase.add(tolerance).compareTo(primaryTotal) >= 0) {
                return primaryOnly;
            }
        }

        throw new BusinessException(
                HttpStatus.CONFLICT,
                "BILL_CHANGED",
                "Bill total increased to Rs." + sessionTotal + " after payment initiation (paid Rs." + paidBase + "). Please re-initiate payment or settle at counter."
        );
    }

    private BigDecimal sumOrdersBaseTotal(List<Order> orders) {
        return orders.stream()
                .map(o -> o.getSubtotal().subtract(o.getDiscountAmount()).max(BigDecimal.ZERO).add(o.getTaxAmount()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @Transactional
    public PaymentDtos.PaymentVerificationResponse recordManualSettlement(PaymentDtos.ManualPaymentRequest req, AuthenticatedUser caller) {
        String tableNum = QrSignatureService.normalizeTable(req.tableNumber());
        PaymentMethod method = parseMethod(req.paymentMethod());

        // Canonical lock order: ALWAYS lock DiningTable BEFORE seats/orders/payments
        tableRepo.findByTableNumberForUpdate(tableNum)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "TABLE_NOT_FOUND", "Table not found: " + tableNum));

        List<Order> targetOrders;
        if (req.orderId() != null && !req.orderId().isBlank()) {
            Order ord = orderRepo.findById(req.orderId())
                    .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND", "Order not found"));
            targetOrders = ord.getSessionId() != null
                    ? orderRepo.findBySessionIdAndStatus(ord.getSessionId(), OrderStatus.UNPAID)
                    : (ord.getStatus() == OrderStatus.UNPAID ? List.of(ord) : List.of());
        } else if (req.seatNumber() != null && req.seatNumber() > 0) {
            targetOrders = orderRepo.findByTableNumberAndSeatNumberAndStatus(tableNum, req.seatNumber(), OrderStatus.UNPAID);
        } else {
            targetOrders = orderRepo.findByTableNumberAndStatus(tableNum, OrderStatus.UNPAID);
        }

        if (targetOrders.isEmpty()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "NO_UNPAID_ORDERS", "No unpaid orders found to settle for " + tableNum);
        }
        for (Order ord : targetOrders) {
            if (!tableNum.equals(ord.getTableNumber())) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "TABLE_ORDER_MISMATCH",
                        "Order " + ord.getId() + " belongs to " + ord.getTableNumber() + ", not " + tableNum);
            }
        }

        // Clamp manual discount to remaining subtotal & compute exact 5% GST so ledger & receipts match 100%
        BigDecimal combinedSubtotal = targetOrders.stream().map(Order::getSubtotal).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal combinedOrderDiscount = targetOrders.stream().map(Order::getDiscountAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal maxDiscount = combinedSubtotal.subtract(combinedOrderDiscount).max(BigDecimal.ZERO);
        BigDecimal requestedDiscount = req.discountAmount() != null ? req.discountAmount().max(BigDecimal.ZERO) : BigDecimal.ZERO;
        BigDecimal discount = requestedDiscount.min(maxDiscount);
        BigDecimal tip = req.tipAmount() != null ? req.tipAmount().max(BigDecimal.ZERO) : BigDecimal.ZERO;
        BigDecimal taxable = maxDiscount.subtract(discount).max(BigDecimal.ZERO);
        BigDecimal totalTax = taxable.multiply(new BigDecimal("0.05")).setScale(0, RoundingMode.HALF_UP);
        BigDecimal cgst = totalTax.divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_UP);
        BigDecimal sgst = totalTax.subtract(cgst);
        BigDecimal finalAmount = taxable.add(totalTax).add(tip);

        BigDecimal changeGiven = BigDecimal.ZERO;
        if (method == PaymentMethod.CASH) {
            if (req.cashTendered() != null && req.cashTendered().compareTo(finalAmount) < 0) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "INSUFFICIENT_CASH",
                        "Cash tendered (" + req.cashTendered() + ") is less than payable amount (" + finalAmount + ")");
            }
            if (req.cashTendered() != null) {
                changeGiven = req.cashTendered().subtract(finalAmount);
            }
        }

        // Prevent waiters from spoofing another staff member as collector
        boolean canOverrideCollector = caller != null && (caller.role() == StaffRole.MANAGER || caller.role() == StaffRole.ADMIN);
        String collector = (canOverrideCollector && req.collectedBy() != null && !req.collectedBy().isBlank())
                ? req.collectedBy()
                : (caller != null ? caller.name() : "Floor Captain");

        int primarySeat = req.seatNumber() != null ? req.seatNumber() : targetOrders.get(0).getSeatNumber();
        Payment payment = new Payment();
        payment.setId("PAY-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        payment.setOrderId(targetOrders.get(0).getId());
        payment.setSessionId(targetOrders.get(0).getSessionId());
        payment.setTableNumber(tableNum);
        payment.setSeatNumber(primarySeat);
        payment.setAmount(finalAmount);
        payment.setTipAmount(tip);
        payment.setDiscountAmount(discount);
        payment.setCashTendered(req.cashTendered());
        payment.setChangeGiven(changeGiven);
        payment.setPaymentMethod(method);
        payment.setBankUtr(req.bankUtr() != null && !req.bankUtr().isBlank()
                ? req.bankUtr()
                : method.name() + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        payment.setCollectedBy(collector);
        payment.setCollectedAtCounter(req.collectedAtCounter());

        finalizeConfirmedPayment(payment, targetOrders, req.collectedAtCounter(), collector);
        return toVerificationResponse(payment, true);
    }

    public PaymentDtos.PaymentVerificationResponse getPaymentStatus(String orderId, String paymentId, String txnRef, AuthenticatedUser caller) {
        Payment payment = resolvePayment(paymentId, null, txnRef, orderId);
        if (caller != null && !caller.isStaff()) {
            if (payment.getSessionId() != null && !Objects.equals(caller.sessionId(), payment.getSessionId())) {
                throw new BusinessException(HttpStatus.FORBIDDEN, "PAYMENT_ACCESS_DENIED", "Cannot view another diner's payment");
            }
        }
        return toVerificationResponse(payment, payment.getStatus() == PaymentStatus.CONFIRMED);
    }

    /**
     * Caller MUST already hold PESSIMISTIC_WRITE lock on DiningTable(payment.getTableNumber())!
     * Settles ALL orders in settledOrders, posts balanced double-entry journal, closes ALL distinct sessions,
     * vacates ALL settled seats in sorted order, and resolves pings for ALL settled seats.
     */
    private void finalizeConfirmedPayment(Payment payment, List<Order> settledOrders, boolean atCounter, String collectorName) {
        payment.setStatus(PaymentStatus.CONFIRMED);
        payment.setConfirmedAt(Instant.now());
        paymentRepo.save(payment);

        Set<String> sessionIdsToClose = new LinkedHashSet<>();
        TreeSet<Integer> seatsToVacate = new TreeSet<>();
        for (Order ord : settledOrders) {
            if (ord.getSessionId() != null) sessionIdsToClose.add(ord.getSessionId());
            seatsToVacate.add(ord.getSeatNumber());
        }
        // Acquire TableSeat locks in canonical ascending order BEFORE mutating Order rows (matches SessionService.transferSeat)
        List<TableSeat> lockedSeats = new ArrayList<>();
        for (int seatNum : seatsToVacate) {
            seatRepo.findByTableNumberAndSeatNumberForUpdate(payment.getTableNumber(), seatNum)
                    .ifPresent(lockedSeats::add);
        }
        for (Order ord : settledOrders) {
            ord.setStatus(OrderStatus.PAID);
            ord.setPaymentMethod(payment.getPaymentMethod().name());
            orderRepo.save(ord);
            completeOrderTicketsAndItems(ord.getId());
        }

        // Balanced double-entry journal across ALL settled orders
        ledgerService.recordPaymentJournal(payment, settledOrders);

        // Close all settled DiningSessions & evict Redis device fingerprint cache
        for (String sid : sessionIdsToClose) {
            sessionRepo.findById(sid).ifPresent(sess -> {
                sess.setStatus("CLOSED");
                sess.setClosedAt(Instant.now());
                sessionRepo.save(sess);
                fingerprintCache.evictSession(sess.getDeviceToken(), sess.getTableNumber(), sess.getSeatNumber());
            });
        }

        // Credit cash either to Manager Counter Till OR to Floor Waiter's cash-in-hand
        if (payment.getPaymentMethod() == PaymentMethod.CASH) {
            if (atCounter) {
                shiftRepo.findFirstByStatusOrderByStartedAtDesc("ACTIVE").ifPresent(shift -> {
                    shift.setCounterCashSales(shift.getCounterCashSales().add(payment.getAmount()));
                    shiftRepo.save(shift);
                });
            } else if (collectorName != null && !collectorName.isBlank()) {
                staffRepo.findByNameIgnoreCase(collectorName).ifPresent(staff -> {
                    staff.setCashCollected(staff.getCashCollected().add(payment.getAmount()));
                    if (payment.getTipAmount().compareTo(BigDecimal.ZERO) > 0) {
                        staff.setTipsEarned(staff.getTipsEarned().add(payment.getTipAmount()));
                    }
                    staffRepo.save(staff);
                });
            }
        } else if (payment.getTipAmount().compareTo(BigDecimal.ZERO) > 0 && collectorName != null) {
            staffRepo.findByNameIgnoreCase(collectorName).ifPresent(staff -> {
                staff.setTipsEarned(staff.getTipsEarned().add(payment.getTipAmount()));
                staffRepo.save(staff);
            });
        }

        // Vacate ALL previously locked settled seats & resolve their pings
        for (TableSeat seat : lockedSeats) {
            seat.setStatus(SeatStatus.VACANT);
            seat.setActiveOrderId(null);
            seat.setActiveSessionId(null);
            seat.setDeviceToken(null);
            seatRepo.save(seat);
        }
        for (int seatNum : seatsToVacate) {
            List<ServicePing> seatPings = pingRepo.findByTableNumberAndSeatNumberAndStatusAndTypeIn(
                    payment.getTableNumber(), seatNum, PingStatus.PENDING, List.of(PingType.PAYMENT, PingType.BILL));
            for (ServicePing p : seatPings) {
                p.setStatus(PingStatus.RESOLVED);
                p.setResolvedAt(Instant.now());
            }
            pingRepo.saveAll(seatPings);
        }

        // Recalculate table summary (including accurate guestCount decrement!)
        tableRepo.findByTableNumberForUpdate(payment.getTableNumber()).ifPresent(table -> {
            List<Order> remainingUnpaid = orderRepo.findByTableNumberAndStatus(table.getTableNumber(), OrderStatus.UNPAID);
            BigDecimal rem = remainingUnpaid.stream().map(Order::getTotalAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
            int remainingOccupiedSeats = seatRepo.findByTableNumberAndStatus(table.getTableNumber(), SeatStatus.OCCUPIED).size();
            table.setCurrentBill(rem);
            if (remainingUnpaid.isEmpty() && remainingOccupiedSeats == 0) {
                table.setStatus(TableStatus.VACANT);
                table.setGuestCount(0);
                table.setKotCount(0);
                table.setSeatedTime(null);
            } else {
                table.setGuestCount(Math.max(1, remainingOccupiedSeats));
            }
            tableRepo.save(table);
        });

        eventPublisher.broadcastAll("PAYMENT_CONFIRMED", payment.getTableNumber(), payment.getSeatNumber(), Map.of(
                "paymentId", payment.getId(),
                "orderId", payment.getOrderId(),
                "settledSeats", new ArrayList<>(seatsToVacate),
                "amount", payment.getAmount(),
                "paymentMethod", payment.getPaymentMethod().name()
        ));
    }

    private void completeOrderTicketsAndItems(String orderId) {
        List<OrderItem> items = itemRepo.findByOrderIdOrderByCreatedAtAsc(orderId);
        for (OrderItem it : items) it.setStage(ItemStage.SERVED);
        itemRepo.saveAll(items);
        List<KdsTicket> tickets = ticketRepo.findByOrderId(orderId);
        for (KdsTicket tk : tickets) tk.setStatus(TicketStatus.COMPLETED);
        ticketRepo.saveAll(tickets);
    }

    private Payment resolvePayment(String paymentId, String rzpOrderId, String txnRef, String orderId) {
        if (paymentId != null && !paymentId.isBlank()) {
            return paymentRepo.findById(paymentId).orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "PAYMENT_NOT_FOUND", "Payment not found"));
        }
        if (rzpOrderId != null && !rzpOrderId.isBlank()) {
            return paymentRepo.findByRazorpayOrderId(rzpOrderId).orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "PAYMENT_NOT_FOUND", "Razorpay order not found"));
        }
        if (txnRef != null && !txnRef.isBlank()) {
            return paymentRepo.findByGatewayRef(txnRef).orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "PAYMENT_NOT_FOUND", "Transaction ref not found"));
        }
        if (orderId != null && !orderId.isBlank()) {
            return paymentRepo.findTopByOrderIdOrderByCreatedAtDesc(orderId).orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "PAYMENT_NOT_FOUND", "No payment found for order"));
        }
        throw new BusinessException(HttpStatus.BAD_REQUEST, "IDENTIFIER_REQUIRED", "Provide paymentId, orderId, or txnRef");
    }

    public boolean verifyHmacConstantTime(String payload, String providedSig, String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] digest = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) sb.append(String.format("%02x", b));
            return MessageDigest.isEqual(sb.toString().getBytes(StandardCharsets.UTF_8), providedSig.trim().toLowerCase().getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            return false;
        }
    }

    private String generateQrBase64(String content) {
        try {
            QRCodeWriter writer = new QRCodeWriter();
            BitMatrix matrix = writer.encode(content, BarcodeFormat.QR_CODE, 260, 260);
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            MatrixToImageWriter.writeToStream(matrix, "PNG", baos);
            return "data:image/png;base64," + Base64.getEncoder().encodeToString(baos.toByteArray());
        } catch (Exception e) {
            return "";
        }
    }

    private String createRazorpayOrderIfConfigured(BigDecimal payable, String txnRef, String tableNumber) {
        String keyId = properties.getPayment().getRazorpayKeyId();
        String keySecret = properties.getPayment().getRazorpayKeySecret();
        if (keyId == null || keyId.isBlank() || keySecret == null || keySecret.isBlank()) {
            return null;
        }
        try {
            long paise = payable.multiply(BigDecimal.valueOf(100)).setScale(0, RoundingMode.HALF_UP).longValueExact();
            String body = objectMapper.writeValueAsString(Map.of(
                    "amount", paise,
                    "currency", "INR",
                    "receipt", txnRef,
                    "notes", Map.of("tableNumber", tableNumber)
            ));
            String basicAuth = Base64.getEncoder().encodeToString((keyId + ":" + keySecret).getBytes(StandardCharsets.UTF_8));
            HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create("https://api.razorpay.com/v1/orders"))
                    .timeout(Duration.ofSeconds(6))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Basic " + basicAuth)
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                String id = objectMapper.readTree(resp.body()).path("id").asText("");
                if (!id.isBlank()) return id;
            }
            throw new BusinessException(HttpStatus.BAD_GATEWAY, "RAZORPAY_ORDER_FAILED", "Payment gateway rejected order creation");
        } catch (BusinessException be) {
            throw be;
        } catch (Exception ex) {
            throw new BusinessException(HttpStatus.BAD_GATEWAY, "RAZORPAY_UNAVAILABLE", "Unable to reach payment gateway");
        }
    }

    private PaymentMethod parseMethod(String raw) {
        if (raw == null || raw.isBlank()) return PaymentMethod.UPI;
        String norm = raw.trim().toUpperCase();
        if (norm.startsWith("UPI") || norm.equals("GPAY") || norm.equals("PHONEPE") || norm.equals("PAYTM")) {
            return PaymentMethod.UPI;
        }
        try {
            return PaymentMethod.valueOf(norm);
        } catch (Exception e) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_PAYMENT_METHOD", "Unsupported payment method: " + raw);
        }
    }

    private String enc(String s) { return URLEncoder.encode(s, StandardCharsets.UTF_8); }

    private PaymentDtos.PaymentVerificationResponse toVerificationResponse(Payment p, boolean settled) {
        return new PaymentDtos.PaymentVerificationResponse(
                true, p.getStatus().name(), p.getId(), p.getOrderId(), p.getTableNumber(), p.getSeatNumber(),
                p.getAmount(), p.getChangeGiven() != null ? p.getChangeGiven() : BigDecimal.ZERO,
                p.getPaymentMethod().name(), p.getBankUtr(),
                p.getConfirmedAt() != null ? p.getConfirmedAt().toString() : null, settled
        );
    }
}
