package com.thoogudeepa.enterprise.service;

import com.thoogudeepa.enterprise.domain.entity.*;
import com.thoogudeepa.enterprise.domain.enums.*;
import com.thoogudeepa.enterprise.dto.ManagerDtos;
import com.thoogudeepa.enterprise.exception.BusinessException;
import com.thoogudeepa.enterprise.repository.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class ManagerService {

    private final ShiftRecordRepository shiftRepo;
    private final WaitingQueueTokenRepository queueRepo;
    private final StaffMemberRepository staffRepo;
    private final PromoOfferRepository promoRepo;
    private final PettyExpenseRepository expenseRepo;
    private final HardwareDeviceRepository hardwareRepo;
    private final DiningTableRepository tableRepo;
    private final PaymentRepository paymentRepo;
    private final OrderRepository orderRepo;
    private final OrderItemRepository itemRepo;
    private final MenuItemRepository menuRepo;
    private final TableService tableService;
    private final RealtimeEventPublisher eventPublisher;

    public ManagerService(ShiftRecordRepository shiftRepo, WaitingQueueTokenRepository queueRepo,
                          StaffMemberRepository staffRepo, PromoOfferRepository promoRepo,
                          PettyExpenseRepository expenseRepo, HardwareDeviceRepository hardwareRepo,
                          DiningTableRepository tableRepo, PaymentRepository paymentRepo,
                          OrderRepository orderRepo, OrderItemRepository itemRepo,
                          MenuItemRepository menuRepo, TableService tableService,
                          RealtimeEventPublisher eventPublisher) {
        this.shiftRepo = shiftRepo;
        this.queueRepo = queueRepo;
        this.staffRepo = staffRepo;
        this.promoRepo = promoRepo;
        this.expenseRepo = expenseRepo;
        this.hardwareRepo = hardwareRepo;
        this.tableRepo = tableRepo;
        this.paymentRepo = paymentRepo;
        this.orderRepo = orderRepo;
        this.itemRepo = itemRepo;
        this.menuRepo = menuRepo;
        this.tableService = tableService;
        this.eventPublisher = eventPublisher;
    }

    // --- M1 / M13: Shifts, Opening Float & Cash Till Reconciliation ---
    public ShiftRecord getActiveShift() {
        return shiftRepo.findFirstByStatusOrderByStartedAtDesc("ACTIVE")
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "NO_ACTIVE_SHIFT", "No active shift found"));
    }

    @Transactional
    public ShiftRecord updateOpeningFloat(BigDecimal openingFloat) {
        ShiftRecord shift = getActiveShift();
        shift.setOpeningFloat(openingFloat);
        return shiftRepo.save(shift);
    }

    @Transactional
    public ShiftRecord toggleCounterLock(boolean locked) {
        ShiftRecord shift = getActiveShift();
        shift.setCounterLocked(locked);
        ShiftRecord saved = shiftRepo.save(shift);
        eventPublisher.broadcastManager("COUNTER_LOCK_UPDATED", Map.of("locked", locked));
        return saved;
    }

    public ManagerDtos.CashTillSummary getCashTillSummary() {
        ShiftRecord shift = getActiveShift();
        BigDecimal expenses = expenseRepo.findByShiftIdOrderByCreatedAtDesc(shift.getId()).stream()
                .map(PettyExpense::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        // Accurate till math: Opening Float + Counter Cash Sales + Waiter Cash Handovers - Petty Expenses
        BigDecimal drawer = shift.getOpeningFloat()
                .add(shift.getCounterCashSales())
                .add(shift.getWaiterCashHandovers())
                .subtract(expenses);
        return new ManagerDtos.CashTillSummary(
                shift.getId(), shift.getShiftName(), shift.getOpeningFloat(),
                shift.getCounterCashSales(), shift.getWaiterCashHandovers(),
                expenses, drawer, shift.isCounterLocked()
        );
    }

    // --- M6: Waiting Queue (with capacity + section matching!) ---
    public List<WaitingQueueToken> getWaitingQueue() {
        return queueRepo.findByStatusInOrderByCreatedAtAsc(List.of(QueueStatus.WAITING, QueueStatus.PAGED));
    }

    @Transactional
    public WaitingQueueToken addQueueToken(ManagerDtos.CreateQueueTokenRequest req) {
        long count = queueRepo.count() + 1;
        WaitingQueueToken token = new WaitingQueueToken();
        token.setId("Q-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        token.setTokenNumber(String.format("Q-%03d", count));
        token.setGuestName(req.guestName().trim());
        token.setPhone(req.phone());
        token.setPartySize(req.partySize());
        token.setPreferredSection(req.preferredSection());
        token.setStatus(QueueStatus.WAITING);
        WaitingQueueToken saved = queueRepo.save(token);
        eventPublisher.broadcastManager("QUEUE_UPDATED", Map.of("tokenId", saved.getId()));
        return saved;
    }

    @Transactional
    public WaitingQueueToken seatQueueToken(String tokenId, String requestedTable) {
        WaitingQueueToken token = queueRepo.findById(tokenId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "TOKEN_NOT_FOUND", "Queue token not found"));
        if (token.getStatus() != QueueStatus.WAITING && token.getStatus() != QueueStatus.PAGED) {
            throw new BusinessException(HttpStatus.CONFLICT, "TOKEN_NOT_ACTIVE", "Queue token is already " + token.getStatus());
        }

        DiningTable chosen;
        if (requestedTable != null && !requestedTable.isBlank()) {
            chosen = tableRepo.findByTableNumber(requestedTable)
                    .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "TABLE_NOT_FOUND", "Table not found"));
            if (chosen.getCapacity() < token.getPartySize()) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "CAPACITY_TOO_SMALL",
                        "Selected table capacity (" + chosen.getCapacity() + ") is smaller than party size (" + token.getPartySize() + ")");
            }
        } else {
            List<DiningTable> vacant = tableRepo.findByStatusOrderByCapacityAscTableNumberAsc(TableStatus.VACANT);
            chosen = vacant.stream()
                    .filter(t -> t.getCapacity() >= token.getPartySize() && t.getSection().equalsIgnoreCase(token.getPreferredSection()))
                    .findFirst()
                    .or(() -> vacant.stream().filter(t -> t.getCapacity() >= token.getPartySize()).findFirst())
                    .orElseThrow(() -> new BusinessException(HttpStatus.CONFLICT, "NO_SUITABLE_TABLE",
                            "No vacant table fits party of " + token.getPartySize()));
        }

        tableService.seatGuests(new com.thoogudeepa.enterprise.dto.TableDtos.SeatGuestsRequest(
                chosen.getTableNumber(), token.getPartySize(), "Floor Captain", "Floor Captain"
        ));
        token.setStatus(QueueStatus.SEATED);
        token.setAssignedTable(chosen.getTableNumber());
        token.setSeatedAt(Instant.now());
        WaitingQueueToken saved = queueRepo.save(token);
        eventPublisher.broadcastManager("QUEUE_UPDATED", Map.of("tokenId", saved.getId(), "assignedTable", chosen.getTableNumber()));
        return saved;
    }

    @Transactional
    public WaitingQueueToken cancelQueueToken(String tokenId) {
        WaitingQueueToken token = queueRepo.findById(tokenId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "TOKEN_NOT_FOUND", "Queue token not found"));
        token.setStatus(QueueStatus.CANCELLED);
        return queueRepo.save(token);
    }

    // --- M7, M9, M14: Staff Roster, Cash Handovers & Unified Tips ---
    public List<StaffMember> getStaffRoster() {
        return staffRepo.findAllByOrderByRoleAscNameAsc();
    }

    @Transactional
    public StaffMember recordCashHandover(ManagerDtos.CashHandoverRequest req) {
        ShiftRecord shift = getActiveShift();
        if (shift.isCounterLocked()) {
            throw new BusinessException(HttpStatus.CONFLICT, "COUNTER_LOCKED", "Cash counter is locked for closing");
        }
        StaffMember staff = staffRepo.findById(req.staffId())
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "STAFF_NOT_FOUND", "Staff member not found"));
        BigDecimal pending = staff.getCashCollected().subtract(staff.getCashHandedOver()).max(BigDecimal.ZERO);
        if (req.amount().compareTo(pending) > 0) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "EXCEEDS_PENDING_CASH",
                    "Handover exceeds pending cash in hand (" + pending + ")");
        }
        staff.setCashHandedOver(staff.getCashHandedOver().add(req.amount()));
        staffRepo.save(staff);

        shift.setWaiterCashHandovers(shift.getWaiterCashHandovers().add(req.amount()));
        shiftRepo.save(shift);
        eventPublisher.broadcastManager("CASH_HANDOVER_RECORDED", Map.of("staffId", staff.getId(), "amount", req.amount()));
        return staff;
    }

    @Transactional
    public StaffMember payStaffTip(ManagerDtos.PayTipRequest req) {
        StaffMember staff = staffRepo.findById(req.staffId())
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "STAFF_NOT_FOUND", "Staff member not found"));
        BigDecimal unpaid = staff.getTipsEarned().subtract(staff.getTipsPaid()).max(BigDecimal.ZERO);
        if (req.amount().compareTo(unpaid) > 0) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "EXCEEDS_UNPAID_TIPS",
                    "Payout exceeds unpaid tips (" + unpaid + ")");
        }
        staff.setTipsPaid(staff.getTipsPaid().add(req.amount()));
        return staffRepo.save(staff);
    }

    // --- M10 / M12: Promo Offers ---
    public List<PromoOffer> getPromos() {
        return promoRepo.findAll();
    }

    @Transactional
    public PromoOffer createPromo(ManagerDtos.CreatePromoRequest req) {
        String code = req.code().trim().toUpperCase();
        if (promoRepo.existsByCodeIgnoreCase(code)) {
            throw new BusinessException(HttpStatus.CONFLICT, "DUPLICATE_PROMO_CODE", "Promo code already exists: " + code);
        }
        String type = req.discountType().trim().toUpperCase();
        if (!type.equals("PERCENT") && !type.equals("FLAT")) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_DISCOUNT_TYPE", "discountType must be PERCENT or FLAT");
        }
        if (type.equals("PERCENT") && req.discountValue().compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_PERCENT", "Percentage discount cannot exceed 100%");
        }
        PromoOffer offer = new PromoOffer();
        offer.setId("PROMO-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase());
        offer.setCode(code);
        offer.setTitle(req.title().trim());
        offer.setDiscountType(type);
        offer.setDiscountValue(req.discountValue());
        offer.setMinOrderAmount(req.minOrderAmount() != null ? req.minOrderAmount() : BigDecimal.ZERO);
        offer.setActive(true);
        return promoRepo.save(offer);
    }

    @Transactional
    public PromoOffer togglePromo(String promoId) {
        PromoOffer offer = promoRepo.findById(promoId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "PROMO_NOT_FOUND", "Promo offer not found"));
        offer.setActive(!offer.isActive());
        return promoRepo.save(offer);
    }

    // --- M13: Petty Expenses ---
    public List<PettyExpense> getPettyExpenses() {
        return expenseRepo.findAllByOrderByCreatedAtDesc();
    }

    @Transactional
    public PettyExpense addPettyExpense(ManagerDtos.CreatePettyExpenseRequest req, String recordedBy) {
        ManagerDtos.CashTillSummary till = getCashTillSummary();
        if (till.counterLocked()) {
            throw new BusinessException(HttpStatus.CONFLICT, "COUNTER_LOCKED", "Cannot add expense while cash counter is locked");
        }
        if (req.amount().compareTo(till.currentDrawerCash()) > 0) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INSUFFICIENT_TILL_CASH",
                    "Expense exceeds available cash in drawer (" + till.currentDrawerCash() + ")");
        }
        PettyExpense exp = new PettyExpense();
        exp.setId("EXP-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        exp.setShiftId(till.shiftId());
        exp.setCategory(req.category().trim());
        exp.setDescription(req.description().trim());
        exp.setAmount(req.amount());
        exp.setRecordedBy(recordedBy != null ? recordedBy : "Manager");
        return expenseRepo.save(exp);
    }

    // --- M11: Real Sales Report (Zero Fake Baselines or Multipliers!) ---
    @Transactional(readOnly = true)
    public ManagerDtos.SalesReportResponse getSalesReport(String period, Instant from, Instant to) {
        Instant end = to != null ? to : Instant.now();
        Instant start = from != null ? from : switch (period != null ? period.toUpperCase() : "TODAY") {
            case "WEEKLY" -> end.minus(7, ChronoUnit.DAYS);
            case "MONTHLY" -> end.minus(30, ChronoUnit.DAYS);
            default -> end.truncatedTo(ChronoUnit.DAYS);
        };

        List<Payment> confirmed = paymentRepo.findByStatusAndConfirmedAtBetweenOrderByConfirmedAtDesc(PaymentStatus.CONFIRMED, start, end);
        BigDecimal totalRevenue = BigDecimal.ZERO;
        BigDecimal totalDiscounts = BigDecimal.ZERO;
        BigDecimal totalTips = BigDecimal.ZERO;
        Map<String, BigDecimal> byMethod = new LinkedHashMap<>();
        List<Map<String, Object>> recentTx = new ArrayList<>();

        for (Payment p : confirmed) {
            BigDecimal netAmount = p.getAmount().subtract(p.getTipAmount()).max(BigDecimal.ZERO);
            totalRevenue = totalRevenue.add(netAmount);
            totalDiscounts = totalDiscounts.add(p.getDiscountAmount());
            totalTips = totalTips.add(p.getTipAmount());
            byMethod.merge(p.getPaymentMethod().name(), netAmount, BigDecimal::add);

            if (recentTx.size() < 25) {
                recentTx.add(Map.of(
                        "paymentId", p.getId(),
                        "orderId", p.getOrderId(),
                        "tableNumber", p.getTableNumber(),
                        "seatNumber", p.getSeatNumber(),
                        "amount", p.getAmount(),
                        "paymentMethod", p.getPaymentMethod().name(),
                        "bankUtr", p.getBankUtr() != null ? p.getBankUtr() : "",
                        "confirmedAt", p.getConfirmedAt() != null ? p.getConfirmedAt().toString() : ""
                ));
            }
        }

        List<Order> paidOrders = orderRepo.findByStatusAndCreatedAtBetweenOrderByCreatedAtDesc(OrderStatus.PAID, start, end);
        BigDecimal totalTax = paidOrders.stream().map(Order::getTaxAmount).reduce(BigDecimal.ZERO, BigDecimal::add);

        Map<String, String> menuCatById = new HashMap<>();
        for (MenuItem mi : menuRepo.findAll()) menuCatById.put(mi.getId(), mi.getCategory());
        Map<String, BigDecimal> byCategory = new LinkedHashMap<>();
        if (!paidOrders.isEmpty()) {
            List<String> paidOrderIds = paidOrders.stream().map(Order::getId).toList();
            for (int i = 0; i < paidOrderIds.size(); i += 500) {
                List<String> chunk = paidOrderIds.subList(i, Math.min(i + 500, paidOrderIds.size()));
                for (Object[] row : itemRepo.sumLineTotalsByMenuItemForOrders(chunk)) {
                    String menuId = row[0] != null ? String.valueOf(row[0]) : "";
                    BigDecimal sum = row[1] instanceof BigDecimal bd ? bd : BigDecimal.ZERO;
                    String cat = menuCatById.getOrDefault(menuId, "Other");
                    byCategory.merge(cat, sum, BigDecimal::add);
                }
            }
        }

        BigDecimal aov = confirmed.isEmpty() ? BigDecimal.ZERO
                : totalRevenue.divide(BigDecimal.valueOf(confirmed.size()), 2, RoundingMode.HALF_UP);

        return new ManagerDtos.SalesReportResponse(
                period != null ? period.toUpperCase() : "TODAY",
                start.toString(), end.toString(),
                totalRevenue, totalTax, totalDiscounts, totalTips,
                confirmed.size(), aov, byMethod, byCategory, recentTx
        );
    }

    // --- M15: Hardware & Printer Health (PING refreshes health instead of degrading ONLINE!) ---
    public List<HardwareDevice> getHardwareDevices() {
        return hardwareRepo.findAllByOrderByNameAsc();
    }

    @Transactional
    public HardwareDevice pingHardwareDevice(String deviceId) {
        HardwareDevice dev = hardwareRepo.findById(deviceId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "DEVICE_NOT_FOUND", "Hardware device not found"));
        dev.setLastPingAt(Instant.now());
        dev.setStatus(dev.getPaperLevelPct() < 15 ? "WARNING" : "ONLINE");
        return hardwareRepo.save(dev);
    }
}
