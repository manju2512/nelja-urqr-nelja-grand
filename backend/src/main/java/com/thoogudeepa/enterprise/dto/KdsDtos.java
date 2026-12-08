package com.thoogudeepa.enterprise.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;

public class KdsDtos {

    public record BumpItemRequest(
            @NotBlank String itemId,
            String ticketId,
            String stage,
            String tableNumber
    ) {}

    public record BatchBumpItemsRequest(
            @NotEmpty List<String> itemIds,
            @NotBlank String stage
    ) {}

    public record BumpTableRequest(
            @NotBlank String ticketId,
            String status
    ) {}

    public record Toggle86Request(
            @NotBlank String itemId,
            Boolean is86,
            @Min(0) Integer prepDelayMinutes
    ) {}

    public record KdsTicketView(
            String id,
            String orderId,
            String tableNumber,
            int seatNumber,
            String serverName,
            String status,
            String source,
            long elapsedMinutes,
            String createdAt,
            List<OrderDtos.OrderItemView> items
    ) {}
}
