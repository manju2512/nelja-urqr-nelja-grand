package com.thoogudeepa.enterprise.controller;

import com.thoogudeepa.enterprise.domain.entity.ServicePing;
import com.thoogudeepa.enterprise.security.AuthenticatedUser;
import com.thoogudeepa.enterprise.service.PingService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/pings")
public class PingController {

    public record CreatePingRequest(
            @Size(max = 32) String tableNumber,
            @Size(max = 32) String table,
            @Positive Integer seatNumber,
            @Size(max = 32) String type,
            @Size(max = 120) String guestName,
            @Size(max = 500) String message
    ) {}

    private final PingService pingService;

    public PingController(PingService pingService) {
        this.pingService = pingService;
    }

    @GetMapping
    public List<ServicePing> listPending(@AuthenticationPrincipal AuthenticatedUser user) {
        if (user != null && !user.isStaff()) {
            return pingService.getPendingPingsForTable(user.tableNumber());
        }
        return pingService.getPendingPings();
    }

    @PostMapping
    public Map<String, Object> create(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody CreatePingRequest req) {
        String requestedTable = req.tableNumber() != null ? req.tableNumber()
                : (req.table() != null ? req.table() : "T-01");
        String table = (user != null && !user.isStaff() && user.tableNumber() != null)
                ? user.tableNumber() : requestedTable;
        Integer seat = (user != null && !user.isStaff() && user.seatNumber() != null)
                ? user.seatNumber()
                : (req.seatNumber() != null ? req.seatNumber() : 1);
        String type = req.type() != null && !req.type().isBlank() ? req.type() : "GENERAL";
        String guestName = req.guestName() != null && !req.guestName().isBlank() ? req.guestName() : "Guest";
        ServicePing ping = pingService.createPing(table, seat, type, guestName, req.message());
        return Map.of("success", true, "ping", ping);
    }

    @PostMapping("/{pingId}/resolve")
    public Map<String, Object> resolve(@PathVariable String pingId) {
        ServicePing ping = pingService.resolvePing(pingId);
        return Map.of("success", true, "ping", ping);
    }
}
