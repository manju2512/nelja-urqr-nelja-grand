package com.thoogudeepa.enterprise.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.Map;

public class PaymentDtos {

    public record InitiatePaymentRequest(
            @NotBlank @Size(max = 64) String orderId,
            @Size(max = 32) String paymentMethod,
            @DecimalMin("0.00") BigDecimal tipAmount,
            @Size(max = 32) String promoCode
    ) {}

    public record InitiatePaymentResponse(
            boolean success,
            String paymentId,
            String txnRef,
            String orderId,
            String tableNumber,
            int seatNumber,
            BigDecimal amount,
            String merchantVpa,
            String merchantName,
            String upiUri,
            String qrDataUrl,
            Map<String, String> appIntents,
            String razorpayOrderId,
            String razorpayKeyId,
            String status,
            boolean demoModeEnabled
    ) {}

    public record VerifyPaymentRequest(
            @Size(max = 64) String orderId,
            @Size(max = 64) String paymentId,
            @Size(max = 64) String txnRef,
            @Size(max = 128) String razorpayOrderId,
            @Size(max = 128) String razorpayPaymentId,
            @Size(max = 256) String razorpaySignature,
            boolean demoConfirm
    ) {}

    public record ManualPaymentRequest(
            @Size(max = 64) String orderId,
            @NotBlank @Size(max = 32) String tableNumber,
            @Positive Integer seatNumber,
            @NotBlank @Size(max = 32) String paymentMethod,
            @DecimalMin("0.00") BigDecimal amount,
            @DecimalMin("0.00") BigDecimal tipAmount,
            @DecimalMin("0.00") BigDecimal discountAmount,
            @DecimalMin("0.00") BigDecimal cashTendered,
            @Size(max = 128) String bankUtr,
            @Size(max = 120) String collectedBy,
            boolean collectedAtCounter,
            boolean vacateAfter
    ) {}

    public record PaymentVerificationResponse(
            boolean success,
            String status,
            String paymentId,
            String orderId,
            String tableNumber,
            int seatNumber,
            BigDecimal amount,
            BigDecimal changeGiven,
            String paymentMethod,
            String bankUtr,
            String confirmedAt,
            boolean settled
    ) {}
}
