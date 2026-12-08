package com.thoogudeepa.enterprise.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import java.util.List;

@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private Jwt jwt = new Jwt();
    private Centrifugo centrifugo = new Centrifugo();
    private Qr qr = new Qr();
    private Payment payment = new Payment();
    private Receipt receipt = new Receipt();
    private Cors cors = new Cors();
    private boolean venueResetEnabled = false;

    public Jwt getJwt() { return jwt; }
    public void setJwt(Jwt jwt) { this.jwt = jwt; }
    public Centrifugo getCentrifugo() { return centrifugo; }
    public void setCentrifugo(Centrifugo centrifugo) { this.centrifugo = centrifugo; }
    public Qr getQr() { return qr; }
    public void setQr(Qr qr) { this.qr = qr; }
    public Payment getPayment() { return payment; }
    public void setPayment(Payment payment) { this.payment = payment; }
    public Receipt getReceipt() { return receipt; }
    public void setReceipt(Receipt receipt) { this.receipt = receipt; }
    public Cors getCors() { return cors; }
    public void setCors(Cors cors) { this.cors = cors; }
    public boolean isVenueResetEnabled() { return venueResetEnabled; }
    public void setVenueResetEnabled(boolean venueResetEnabled) { this.venueResetEnabled = venueResetEnabled; }

    public static class Jwt {
        private long expirationMs = 43200000L;
        private String rsaPrivateKeyPem = "";
        private String rsaPublicKeyPem = "";
        public long getExpirationMs() { return expirationMs; }
        public void setExpirationMs(long expirationMs) { this.expirationMs = expirationMs; }
        public String getRsaPrivateKeyPem() { return rsaPrivateKeyPem; }
        public void setRsaPrivateKeyPem(String rsaPrivateKeyPem) { this.rsaPrivateKeyPem = rsaPrivateKeyPem; }
        public String getRsaPublicKeyPem() { return rsaPublicKeyPem; }
        public void setRsaPublicKeyPem(String rsaPublicKeyPem) { this.rsaPublicKeyPem = rsaPublicKeyPem; }
    }

    public static class Centrifugo {
        private boolean enabled = false;
        private String apiUrl = "http://localhost:8000/api";
        private String apiKey = "thoogudeepa-centrifugo-api-key-2026";
        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public String getApiUrl() { return apiUrl; }
        public void setApiUrl(String apiUrl) { this.apiUrl = apiUrl; }
        public String getApiKey() { return apiKey; }
        public void setApiKey(String apiKey) { this.apiKey = apiKey; }
    }

    public static class Qr {
        private String hmacSecret = "thoogudeepa-dev-only-qr-hmac-secret";
        private boolean requireSignature = true;
        public String getHmacSecret() { return hmacSecret; }
        public void setHmacSecret(String hmacSecret) { this.hmacSecret = hmacSecret; }
        public boolean isRequireSignature() { return requireSignature; }
        public void setRequireSignature(boolean requireSignature) { this.requireSignature = requireSignature; }
    }

    public static class Payment {
        private String merchantVpa = "neljagrand@okicici";
        private String merchantName = "Nelja Grand";
        private String razorpayKeyId = "";
        private String razorpayKeySecret = "";
        private String razorpayWebhookSecret = "";
        private boolean demoPaymentEnabled = false;
        public String getMerchantVpa() { return merchantVpa; }
        public void setMerchantVpa(String merchantVpa) { this.merchantVpa = merchantVpa; }
        public String getMerchantName() { return merchantName; }
        public void setMerchantName(String merchantName) { this.merchantName = merchantName; }
        public String getRazorpayKeyId() { return razorpayKeyId; }
        public void setRazorpayKeyId(String razorpayKeyId) { this.razorpayKeyId = razorpayKeyId; }
        public String getRazorpayKeySecret() { return razorpayKeySecret; }
        public void setRazorpayKeySecret(String razorpayKeySecret) { this.razorpayKeySecret = razorpayKeySecret; }
        public String getRazorpayWebhookSecret() { return razorpayWebhookSecret; }
        public void setRazorpayWebhookSecret(String razorpayWebhookSecret) { this.razorpayWebhookSecret = razorpayWebhookSecret; }
        public boolean isDemoPaymentEnabled() { return demoPaymentEnabled; }
        public void setDemoPaymentEnabled(boolean demoPaymentEnabled) { this.demoPaymentEnabled = demoPaymentEnabled; }
    }

    public static class Receipt {
        private String publicUrl = "http://localhost:3001";
        private String resendApiKey = "";
        private String fromEmail = "receipts@nelja.in";
        private String whatsappAccessToken = "";
        private String whatsappPhoneNumberId = "";
        public String getPublicUrl() { return publicUrl; }
        public void setPublicUrl(String publicUrl) { this.publicUrl = publicUrl; }
        public String getResendApiKey() { return resendApiKey; }
        public void setResendApiKey(String resendApiKey) { this.resendApiKey = resendApiKey; }
        public String getFromEmail() { return fromEmail; }
        public void setFromEmail(String fromEmail) { this.fromEmail = fromEmail; }
        public String getWhatsappAccessToken() { return whatsappAccessToken; }
        public void setWhatsappAccessToken(String whatsappAccessToken) { this.whatsappAccessToken = whatsappAccessToken; }
        public String getWhatsappPhoneNumberId() { return whatsappPhoneNumberId; }
        public void setWhatsappPhoneNumberId(String whatsappPhoneNumberId) { this.whatsappPhoneNumberId = whatsappPhoneNumberId; }
    }

    public static class Cors {
        private List<String> allowedOrigins = List.of("http://localhost:3001", "http://127.0.0.1:3001");
        public List<String> getAllowedOrigins() { return allowedOrigins; }
        public void setAllowedOrigins(List<String> allowedOrigins) { this.allowedOrigins = allowedOrigins; }
    }
}
