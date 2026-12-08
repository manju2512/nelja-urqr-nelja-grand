package com.thoogudeepa.enterprise.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.List;

public class OrderDtos {

    public record OrderItemInput(
            String menuItemId,
            @NotBlank String name,
            @Min(1) @Max(50) int quantity,
            String selectedOption,
            List<String> addOns,
            String notes,
            Integer seatNumber
    ) {}

    public record CreateOrderRequest(
            @NotBlank String tableNumber,
            @Min(1) @Max(12) Integer seatNumber,
            String guestName,
            @Min(1) @Max(20) Integer guestCount,
            @NotEmpty @Valid List<OrderItemInput> items,
            String deviceToken,
            String sessionId,
            String source,
            String serverName,
            String idempotencyKey,
            String promoCode
    ) {}

    public record AddItemsRequest(
            @NotEmpty @Valid List<OrderItemInput> items,
            String source,
            String serverName
    ) {}

    public record OrderItemView(
            String id,
            String orderId,
            String ticketId,
            String menuItemId,
            String tableNumber,
            int seatNumber,
            String name,
            int quantity,
            BigDecimal unitPrice,
            BigDecimal addOnsTotal,
            BigDecimal lineTotal,
            String stage,
            String prepMode,
            String selectedOption,
            List<String> addOns,
            String notes
    ) {}

    public record OrderResponse(
            boolean success,
            String orderId,
            String ticketId,
            String tableNumber,
            int seatNumber,
            BigDecimal subtotal,
            BigDecimal discountAmount,
            BigDecimal cgstAmount,
            BigDecimal sgstAmount,
            BigDecimal taxAmount,
            BigDecimal totalAmount,
            int itemCount,
            boolean idempotent,
            List<OrderItemView> items
    ) {}
}
