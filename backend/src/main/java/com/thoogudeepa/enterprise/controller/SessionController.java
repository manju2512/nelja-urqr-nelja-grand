package com.thoogudeepa.enterprise.controller;

import com.thoogudeepa.enterprise.security.AuthenticatedUser;
import com.thoogudeepa.enterprise.service.SessionService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1")
public class SessionController {

    public record VerifySessionRequest(
            @Size(max = 32) String tableNumber,
            @Size(max = 32) String table,
            @Positive Integer seatNumber,
            @Positive Integer seat,
            @Size(max = 128) String deviceToken,
            @Size(max = 128) String sig
    ) {}

    public record TransferSeatRequest(
            @Size(max = 128) String deviceToken,
            @NotBlank @Size(max = 64) String orderId,
            @NotBlank @Size(max = 32) String toTable,
            @Positive Integer toSeat
    ) {}

    private final SessionService sessionService;

    public SessionController(SessionService sessionService) {
        this.sessionService = sessionService;
    }

    @GetMapping("/session/verify")
    public Map<String, Object> verifyGet(
            @RequestParam(name = "table", required = false) String table,
            @RequestParam(name = "tableNumber", required = false) String tableNumber,
            @RequestParam(name = "seat", required = false) Integer seat,
            @RequestParam(name = "seatNumber", required = false) Integer seatNumber,
            @RequestParam(name = "deviceToken", required = false) String deviceToken,
            @RequestParam(name = "sig", required = false) String sig) {
        return sessionService.verifySession(
                table != null ? table : tableNumber,
                seat != null ? seat : seatNumber,
                deviceToken, sig
        );
    }

    @PostMapping("/session/verify")
    public Map<String, Object> verifyPost(@Valid @RequestBody VerifySessionRequest req) {
        String table = req.tableNumber() != null ? req.tableNumber()
                : (req.table() != null ? req.table() : "T-01");
        Integer seat = req.seatNumber() != null ? req.seatNumber()
                : (req.seat() != null ? req.seat() : 1);
        return sessionService.verifySession(table, seat, req.deviceToken(), req.sig());
    }

    @PostMapping("/session/transfer")
    public Map<String, Object> transfer(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody TransferSeatRequest req) {
        String effectiveDevice = (user != null && !user.isStaff()) ? user.id() : req.deviceToken();
        int toSeat = req.toSeat() != null ? req.toSeat() : 1;
        return sessionService.transferSeat(user, effectiveDevice, req.orderId(), req.toTable(), toSeat);
    }

    @GetMapping("/qr/signatures")
    public Map<String, Object> qrSignatures() {
        return sessionService.generateAllSignatures();
    }
}
