package com.thoogudeepa.enterprise.controller;

import com.thoogudeepa.enterprise.dto.PaymentDtos;
import com.thoogudeepa.enterprise.security.AuthenticatedUser;
import com.thoogudeepa.enterprise.service.PaymentService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/payments")
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping("/initiate")
    public PaymentDtos.InitiatePaymentResponse initiate(
            @Valid @RequestBody PaymentDtos.InitiatePaymentRequest req,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return paymentService.initiatePayment(req, user);
    }

    @GetMapping("/verify")
    public PaymentDtos.PaymentVerificationResponse verifyGet(
            @RequestParam(required = false) String orderId,
            @RequestParam(required = false) String paymentId,
            @RequestParam(required = false) String txnRef,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return paymentService.getPaymentStatus(orderId, paymentId, txnRef, user);
    }

    @PostMapping("/verify")
    public PaymentDtos.PaymentVerificationResponse verifyPost(@Valid @RequestBody PaymentDtos.VerifyPaymentRequest req, @AuthenticationPrincipal AuthenticatedUser user) {
        return paymentService.verifyPayment(req, user);
    }

    @PostMapping("/webhook")
    public Map<String, Object> webhook(@RequestBody String rawBody,
                                       @RequestHeader(value = "x-razorpay-signature", required = false) String sig) {
        return paymentService.handleRazorpayWebhook(rawBody, sig);
    }

    @PostMapping("/manual")
    public PaymentDtos.PaymentVerificationResponse manualSettlement(
            @Valid @RequestBody PaymentDtos.ManualPaymentRequest req,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return paymentService.recordManualSettlement(req, user);
    }
}
