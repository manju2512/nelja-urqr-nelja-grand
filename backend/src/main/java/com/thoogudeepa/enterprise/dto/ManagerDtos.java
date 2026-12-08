package com.thoogudeepa.enterprise.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

public class ManagerDtos {

    public record UpdateFloatRequest(@NotNull @DecimalMin("0.00") BigDecimal openingFloat) {}
    public record ToggleCounterLockRequest(boolean locked) {}

    public record CreateQueueTokenRequest(
            @NotBlank String guestName,
            String phone,
            @Min(1) @Max(20) int partySize,
            @NotBlank String preferredSection
    ) {}

    public record SeatQueueTokenRequest(String tableNumber) {}

    public record CashHandoverRequest(
            @NotBlank String staffId,
            @NotNull @DecimalMin("0.01") BigDecimal amount
    ) {}

    public record PayTipRequest(
            @NotBlank String staffId,
            @NotNull @DecimalMin("0.01") BigDecimal amount
    ) {}

    public record CreatePromoRequest(
            @NotBlank String code,
            @NotBlank String title,
            @NotBlank String discountType,
            @NotNull @DecimalMin("0.01") BigDecimal discountValue,
            @DecimalMin("0.00") BigDecimal minOrderAmount
    ) {}

    public record CreatePettyExpenseRequest(
            @NotBlank String category,
            @NotBlank String description,
            @NotNull @DecimalMin("0.01") BigDecimal amount
    ) {}

    public record SalesReportResponse(
            String period,
            String fromDate,
            String toDate,
            BigDecimal totalRevenue,
            BigDecimal totalTax,
            BigDecimal totalDiscounts,
            BigDecimal totalTips,
            long totalTransactions,
            BigDecimal averageOrderValue,
            Map<String, BigDecimal> paymentMethodBreakdown,
            Map<String, BigDecimal> categoryBreakdown,
            List<Map<String, Object>> recentTransactions
    ) {}

    public record CashTillSummary(
            String shiftId,
            String shiftName,
            BigDecimal openingFloat,
            BigDecimal counterCashSales,
            BigDecimal waiterCashHandovers,
            BigDecimal totalPettyExpenses,
            BigDecimal currentDrawerCash,
            boolean counterLocked
    ) {}
}
