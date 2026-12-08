package com.thoogudeepa.enterprise.controller;

import com.thoogudeepa.enterprise.service.ReceiptService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/receipts")
public class ReceiptController {

    public record SendReceiptRequest(
            @Size(max = 64) String invoiceNumber,
            @Size(max = 32) String tableNumber,
            @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal total,
            @Size(max = 128) String bankUtr,
            @Size(max = 32) String phone,
            @Size(max = 160) String email
    ) {}

    private final ReceiptService receiptService;

    public ReceiptController(ReceiptService receiptService) {
        this.receiptService = receiptService;
    }

    @PostMapping("/send")
    public Map<String, Object> send(@Valid @RequestBody SendReceiptRequest req) {
        Map<String, Object> payload = new LinkedHashMap<>();
        if (req.invoiceNumber() != null) payload.put("invoiceNumber", req.invoiceNumber());
        if (req.tableNumber() != null) payload.put("tableNumber", req.tableNumber());
        if (req.total() != null) payload.put("total", req.total());
        if (req.bankUtr() != null) payload.put("bankUtr", req.bankUtr());
        if (req.phone() != null) payload.put("phone", req.phone());
        if (req.email() != null) payload.put("email", req.email());
        return receiptService.buildAndDispatchReceipt(payload);
    }
}
