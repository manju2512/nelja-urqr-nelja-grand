package com.thoogudeepa.enterprise.security;

import com.thoogudeepa.enterprise.config.AppProperties;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;
import java.util.Arrays;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@Service
public class QrSignatureService {

    private final byte[] secretBytes;
    private final boolean requireSignature;

    public QrSignatureService(AppProperties properties, Environment environment) {
        String secret = properties.getQr().getHmacSecret();
        boolean isProd = Arrays.asList(environment.getActiveProfiles()).contains("prod");
        if (isProd && (secret == null || secret.isBlank() || secret.contains("dev-only"))) {
            throw new IllegalStateException("Production profile requires a strong custom QR_HMAC_SECRET");
        }
        this.secretBytes = secret.getBytes(StandardCharsets.UTF_8);
        this.requireSignature = properties.getQr().isRequireSignature();
    }

    public boolean isRequireSignature() {
        return requireSignature;
    }

    public String sign(String tableNumber, int seatNumber) {
        String payload = normalizeTable(tableNumber) + ":" + seatNumber;
        return computeHmacHex(payload).substring(0, 32);
    }

    public boolean verify(String tableNumber, int seatNumber, String providedSig) {
        if (providedSig == null || providedSig.isBlank()) {
            return !requireSignature;
        }
        String expected = sign(tableNumber, seatNumber);
        // Constant-time comparison prevents timing side-channel attacks
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                providedSig.trim().toLowerCase().getBytes(StandardCharsets.UTF_8)
        );
    }

    public String computeHmacHex(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secretBytes, "HmacSHA256"));
            byte[] digest = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("HMAC-SHA256 computation failed", e);
        }
    }

    public static String normalizeTable(String raw) {
        if (raw == null || raw.isBlank()) return "T-01";
        String digits = raw.replaceAll("[^0-9]", "");
        if (digits.isEmpty()) return raw.trim().toUpperCase();
        int num = Integer.parseInt(digits);
        return String.format("T-%02d", num);
    }
}
