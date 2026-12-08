package com.thoogudeepa.enterprise.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.math.BigDecimal;
import java.util.List;

public class TableDtos {

    public record SeatGuestsRequest(
            @NotBlank String tableNumber,
            @Min(1) int guestCount,
            String serverName,
            String captainName
    ) {}

    public record VacateRequest(
            @NotBlank String tableNumber,
            Integer seatNumber,
            String voidReason,
            boolean compOrder
    ) {}

    public record MergeTablesRequest(
            @NotBlank String primaryTableNumber,
            @NotEmpty List<String> peerTableNumbers,
            boolean confirm
    ) {}

    public record UnmergeTableRequest(
            @NotBlank String tableNumber
    ) {}

    public record MergeChairsRequest(
            @NotBlank String tableNumber,
            @NotEmpty List<Integer> seatNumbers
    ) {}

    public record SeatView(
            String id,
            String tableNumber,
            int seatNumber,
            String status,
            String activeOrderId,
            String mergedGroupKey
    ) {}

    public record TableView(
            String id,
            String tableNumber,
            String section,
            int capacity,
            String status,
            int guestCount,
            BigDecimal currentBill,
            String serverName,
            int kotCount,
            String mergeGroupId,
            boolean mergeConfirmed,
            List<Integer> removedChairs,
            String seatedTime,
            List<SeatView> seats
    ) {}
}
