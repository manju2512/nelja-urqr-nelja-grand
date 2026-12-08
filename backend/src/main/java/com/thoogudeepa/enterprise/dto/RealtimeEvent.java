package com.thoogudeepa.enterprise.dto;

import java.time.Instant;
import java.util.Map;

public record RealtimeEvent(
        String type,
        String tableNumber,
        Integer seatNumber,
        Map<String, Object> payload,
        String timestamp
) {
    public static RealtimeEvent of(String type, String tableNumber, Integer seatNumber, Map<String, Object> payload) {
        return new RealtimeEvent(type, tableNumber, seatNumber, payload, Instant.now().toString());
    }
}
