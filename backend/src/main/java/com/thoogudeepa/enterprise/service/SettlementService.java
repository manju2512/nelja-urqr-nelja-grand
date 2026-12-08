package com.thoogudeepa.enterprise.service;

import com.thoogudeepa.enterprise.domain.entity.SettlementSession;
import com.thoogudeepa.enterprise.domain.enums.PaymentStatus;
import com.thoogudeepa.enterprise.exception.BusinessException;
import com.thoogudeepa.enterprise.repository.PaymentRepository;
import com.thoogudeepa.enterprise.repository.SettlementSessionRepository;
import com.thoogudeepa.enterprise.security.QrSignatureService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class SettlementService {

    private final SettlementSessionRepository repo;
    private final PaymentRepository paymentRepo;
    private final RealtimeEventPublisher eventPublisher;

    public SettlementService(SettlementSessionRepository repo, PaymentRepository paymentRepo, RealtimeEventPublisher eventPublisher) {
        this.repo = repo;
        this.paymentRepo = paymentRepo;
        this.eventPublisher = eventPublisher;
    }

    public Map<String, Object> getSessionsAndBills(String tableNumber) {
        List<SettlementSession> rows = (tableNumber != null && !tableNumber.isBlank())
                ? repo.findByTableNumber(QrSignatureService.normalizeTable(tableNumber))
                : repo.findAll();

        Map<String, SettlementSession> activeSessions = new LinkedHashMap<>();
        Map<String, SettlementSession> settledBills = new LinkedHashMap<>();
        for (SettlementSession row : rows) {
            if (row.isSettled()) settledBills.put(row.getSessionKey(), row);
            else activeSessions.put(row.getSessionKey(), row);
        }
        return Map.of("sessions", activeSessions, "settledBills", settledBills);
    }

    @Transactional
    public Map<String, Object> handleAction(Map<String, Object> body) {
        String action = String.valueOf(body.getOrDefault("action", "")).toUpperCase();
        String rawTable = body.get("tableNumber") != null ? String.valueOf(body.get("tableNumber")) : "T-01";
        String tableNum = QrSignatureService.normalizeTable(rawTable);
        Integer seatNum = body.get("seatNumber") instanceof Number n ? n.intValue() : null;
        // Strict seat-isolated session key so Chair 1 never leaks UPI verification to Chair 2!
        String key = seatNum != null ? tableNum + "-CHAIR-" + seatNum : tableNum;

        switch (action) {
            case "INITIATE" -> {
                SettlementSession s = repo.findById(key).orElseGet(SettlementSession::new);
                s.setSessionKey(key);
                s.setTableNumber(tableNum);
                s.setSeatNumber(seatNum);
                s.setPaymentMethod(String.valueOf(body.getOrDefault("paymentMethod", "UPI")));
                s.setAmount(parseNonNegativeDecimal(body.get("amount")));
                s.setUpiVerified(Boolean.TRUE.equals(body.get("upiVerified")));
                s.setSettled(false);
                s.setInitiatedBy(String.valueOf(body.getOrDefault("initiatedBy", "Waiter")));
                repo.save(s);
                eventPublisher.broadcastAll("SETTLEMENT_INITIATED", tableNum, seatNum, Map.of("sessionKey", key));
                return Map.of("success", true, "session", s);
            }
            case "RECORD_BILL" -> {
                // Reject forged/shadow RECORD_BILL writes unless backed by a genuine CONFIRMED Payment in PaymentService
                boolean hasConfirmedPayment = paymentRepo.existsByTableNumberAndStatusAndConfirmedAtAfter(
                        tableNum, PaymentStatus.CONFIRMED, Instant.now().minus(30, ChronoUnit.MINUTES));
                if (!hasConfirmedPayment) {
                    throw new BusinessException(HttpStatus.CONFLICT, "NO_CONFIRMED_PAYMENT",
                            "Cannot record settled bill snapshot without a confirmed payment for " + tableNum);
                }
                SettlementSession s = repo.findById(key).orElseGet(SettlementSession::new);
                s.setSessionKey(key);
                s.setTableNumber(tableNum);
                s.setSeatNumber(seatNum);
                s.setPaymentMethod(String.valueOf(body.getOrDefault("paymentMethod", "UPI")));
                s.setAmount(parseNonNegativeDecimal(body.get("amount")));
                s.setUpiVerified(true);
                s.setSettled(true);
                s.setInvoiceNumber(String.valueOf(body.getOrDefault("invoiceNumber", "INV-" + System.currentTimeMillis())));
                s.setBankUtr(String.valueOf(body.getOrDefault("bankUtr", "")));
                if (body.get("snapshotJson") != null) {
                    s.setSnapshotJson(String.valueOf(body.get("snapshotJson")));
                }
                repo.save(s);
                eventPublisher.broadcastAll("BILL_SETTLED", tableNum, seatNum, Map.of("sessionKey", key, "invoiceNumber", s.getInvoiceNumber()));
                return Map.of("success", true, "snapshot", s);
            }
            case "CLEAR", "CLEAR_SESSION", "CLEAR_BILL" -> {
                repo.deleteById(key);
                eventPublisher.broadcastAll("SETTLEMENT_CLEARED", tableNum, seatNum, Map.of("sessionKey", key));
                return Map.of("success", true, "clearedKey", key);
            }
            case "VACATE" -> {
                repo.deleteByTableNumber(tableNum);
                return Map.of("success", true, "tableNumber", tableNum);
            }
            default -> {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "UNSUPPORTED_ACTION", "Unsupported settlement action: " + action);
            }
        }
    }

    private BigDecimal parseNonNegativeDecimal(Object raw) {
        if (raw == null) return BigDecimal.ZERO;
        try {
            BigDecimal val = new BigDecimal(String.valueOf(raw));
            return val.compareTo(BigDecimal.ZERO) < 0 ? BigDecimal.ZERO : val;
        } catch (NumberFormatException e) {
            return BigDecimal.ZERO;
        }
    }
}
