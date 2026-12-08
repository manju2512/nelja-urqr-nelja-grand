package com.thoogudeepa.enterprise.controller;

import com.thoogudeepa.enterprise.security.AuthenticatedUser;
import com.thoogudeepa.enterprise.service.SettlementService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/settlement")
public class SettlementController {

    public record SettlementActionRequest(
            @NotBlank @Size(max = 32) String action,
            @Size(max = 32) String tableNumber,
            @Positive Integer seatNumber,
            @Size(max = 24) String paymentMethod,
            @DecimalMin("0.00") BigDecimal amount,
            Boolean upiVerified,
            @Size(max = 64) String initiatedBy,
            @Size(max = 64) String invoiceNumber,
            @Size(max = 128) String bankUtr,
            @Size(max = 16384) String snapshotJson
    ) {}

    private final SettlementService settlementService;

    public SettlementController(SettlementService settlementService) {
        this.settlementService = settlementService;
    }

    @GetMapping("/session")
    public Map<String, Object> getSessions(
            @RequestParam(required = false) String tableNumber,
            @AuthenticationPrincipal AuthenticatedUser user) {
        String effectiveTable = (user != null && !user.isStaff()) ? user.tableNumber() : tableNumber;
        return settlementService.getSessionsAndBills(effectiveTable);
    }

    @PostMapping("/session")
    public Map<String, Object> mutateSession(@Valid @RequestBody SettlementActionRequest req) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("action", req.action());
        if (req.tableNumber() != null) payload.put("tableNumber", req.tableNumber());
        if (req.seatNumber() != null) payload.put("seatNumber", req.seatNumber());
        if (req.paymentMethod() != null) payload.put("paymentMethod", req.paymentMethod());
        if (req.amount() != null) payload.put("amount", req.amount());
        if (req.upiVerified() != null) payload.put("upiVerified", req.upiVerified());
        if (req.initiatedBy() != null) payload.put("initiatedBy", req.initiatedBy());
        if (req.invoiceNumber() != null) payload.put("invoiceNumber", req.invoiceNumber());
        if (req.bankUtr() != null) payload.put("bankUtr", req.bankUtr());
        if (req.snapshotJson() != null) payload.put("snapshotJson", req.snapshotJson());
        return settlementService.handleAction(payload);
    }
}
