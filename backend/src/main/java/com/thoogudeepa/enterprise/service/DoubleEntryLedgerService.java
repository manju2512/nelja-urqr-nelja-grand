package com.thoogudeepa.enterprise.service;

import com.thoogudeepa.enterprise.domain.entity.JournalEntry;
import com.thoogudeepa.enterprise.domain.entity.JournalLine;
import com.thoogudeepa.enterprise.domain.entity.Order;
import com.thoogudeepa.enterprise.domain.entity.Payment;
import com.thoogudeepa.enterprise.repository.JournalEntryRepository;
import com.thoogudeepa.enterprise.repository.JournalLineRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class DoubleEntryLedgerService {

    private final JournalEntryRepository entryRepo;
    private final JournalLineRepository lineRepo;

    public DoubleEntryLedgerService(JournalEntryRepository entryRepo, JournalLineRepository lineRepo) {
        this.entryRepo = entryRepo;
        this.lineRepo = lineRepo;
    }

    @Transactional
    public void recordPaymentJournal(Payment payment, List<Order> settledOrders) {
        String entryId = "JRN-" + UUID.randomUUID().toString().substring(0, 10).toUpperCase();
        JournalEntry entry = new JournalEntry();
        entry.setId(entryId);
        entry.setReferenceType("PAYMENT");
        entry.setReferenceId(payment.getId());
        entry.setSessionId(payment.getSessionId());
        entry.setTableNumber(payment.getTableNumber());
        entry.setDescription("Settlement " + payment.getPaymentMethod() + " for " + payment.getTableNumber() + " (" + settledOrders.size() + " batch(es))");
        entryRepo.save(entry);

        BigDecimal totalCgst = settledOrders.stream().map(Order::getCgstAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalSgst = settledOrders.stream().map(Order::getSgstAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal orderDiscounts = settledOrders.stream().map(Order::getDiscountAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal manualDiscount = payment.getDiscountAmount() != null ? payment.getDiscountAmount() : BigDecimal.ZERO;
        BigDecimal tip = payment.getTipAmount() != null ? payment.getTipAmount() : BigDecimal.ZERO;
        BigDecimal paidAmount = payment.getAmount();

        // Clamp GST if total paid is less than tax (e.g. heavy manual override) so trial balance ALWAYS balances
        BigDecimal remainingForTaxAndFood = paidAmount.subtract(tip).max(BigDecimal.ZERO);
        BigDecimal totalTax = totalCgst.add(totalSgst);
        if (totalTax.compareTo(remainingForTaxAndFood) > 0) {
            totalCgst = remainingForTaxAndFood.divide(BigDecimal.valueOf(2), 2, java.math.RoundingMode.HALF_UP);
            totalSgst = remainingForTaxAndFood.subtract(totalCgst);
        }
        BigDecimal foodNet = paidAmount.subtract(totalCgst).subtract(totalSgst).subtract(tip).max(BigDecimal.ZERO);
        BigDecimal grossDiscount = orderDiscounts.add(manualDiscount);

        List<JournalLine> lines = new ArrayList<>();
        String assetCode = switch (payment.getPaymentMethod()) {
            case CASH -> payment.isCollectedAtCounter() ? "1010-CASH-TILL" : "1020-WAITER-CASH";
            case CARD -> "1040-CARD-RECEIVABLE";
            default -> "1030-UPI-BANK";
        };
        if (paidAmount.compareTo(BigDecimal.ZERO) > 0) {
            lines.add(debit(entryId, assetCode, payment.getPaymentMethod().name() + " Settlement", paidAmount));
        }
        if (grossDiscount.compareTo(BigDecimal.ZERO) > 0) {
            lines.add(debit(entryId, "4090-DISCOUNTS-ALLOWED", "Discounts & Comps Allowed", grossDiscount));
        }

        BigDecimal grossFoodCredit = foodNet.add(grossDiscount);
        if (grossFoodCredit.compareTo(BigDecimal.ZERO) > 0) {
            lines.add(credit(entryId, "4010-FOOD-SALES", "Food & Beverage Revenue", grossFoodCredit));
        }
        if (totalCgst.compareTo(BigDecimal.ZERO) > 0) {
            lines.add(credit(entryId, "2110-CGST-PAYABLE", "CGST Payable (2.5%)", totalCgst));
        }
        if (totalSgst.compareTo(BigDecimal.ZERO) > 0) {
            lines.add(credit(entryId, "2120-SGST-PAYABLE", "SGST Payable (2.5%)", totalSgst));
        }
        if (tip.compareTo(BigDecimal.ZERO) > 0) {
            lines.add(credit(entryId, "2210-TIPS-PAYABLE", "Staff Tips Pool", tip));
        }

        BigDecimal totalDr = lines.stream().map(JournalLine::getDebitAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalCr = lines.stream().map(JournalLine::getCreditAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (totalDr.compareTo(totalCr) != 0) {
            throw new IllegalStateException("Unbalanced double-entry journal " + entryId + ": DR=" + totalDr + " CR=" + totalCr);
        }
        lineRepo.saveAll(lines);
    }

    private JournalLine debit(String entryId, String code, String name, BigDecimal amount) {
        JournalLine l = new JournalLine();
        l.setId("JLN-" + UUID.randomUUID().toString().substring(0, 10).toUpperCase());
        l.setEntryId(entryId);
        l.setAccountCode(code);
        l.setAccountName(name);
        l.setDebitAmount(amount);
        l.setCreditAmount(BigDecimal.ZERO);
        return l;
    }

    private JournalLine credit(String entryId, String code, String name, BigDecimal amount) {
        JournalLine l = new JournalLine();
        l.setId("JLN-" + UUID.randomUUID().toString().substring(0, 10).toUpperCase());
        l.setEntryId(entryId);
        l.setAccountCode(code);
        l.setAccountName(name);
        l.setDebitAmount(BigDecimal.ZERO);
        l.setCreditAmount(amount);
        return l;
    }
}
