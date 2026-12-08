package com.thoogudeepa.enterprise.service;

import com.thoogudeepa.enterprise.config.AppProperties;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;

@Service
public class ReceiptService {

    private final AppProperties properties;

    public ReceiptService(AppProperties properties) {
        this.properties = properties;
    }

    public Map<String, Object> buildAndDispatchReceipt(Map<String, Object> req) {
        String invoiceNumber = HtmlUtils.htmlEscape(String.valueOf(req.getOrDefault("invoiceNumber", "INV-NG")));
        String tableNumber = HtmlUtils.htmlEscape(String.valueOf(req.getOrDefault("tableNumber", "T-01")));
        String total = HtmlUtils.htmlEscape(String.valueOf(req.getOrDefault("total", "0")));
        String bankUtr = HtmlUtils.htmlEscape(String.valueOf(req.getOrDefault("bankUtr", "")));
        String phone = req.get("phone") != null ? String.valueOf(req.get("phone")).replaceAll("[^0-9]", "") : "";
        String brand = properties.getPayment().getMerchantName();

        String receiptText = String.format(
                "%s (Powered by Nelja — UrQr)\nInvoice: %s\nTable: %s\nTotal Paid: Rs.%s\nRef: %s\nThank you for dining with us!",
                brand, invoiceNumber, tableNumber, total, bankUtr
        );

        String waLink = phone.isEmpty()
                ? "https://wa.me/?text=" + URLEncoder.encode(receiptText, StandardCharsets.UTF_8)
                : "https://wa.me/" + (phone.length() == 10 ? "91" + phone : phone)
                  + "?text=" + URLEncoder.encode(receiptText, StandardCharsets.UTF_8);

        return Map.of(
                "success", true,
                "invoiceNumber", invoiceNumber,
                "tableNumber", tableNumber,
                "total", total,
                "receiptText", receiptText,
                "deliveryStatus", Map.of(
                        "whatsapp", "LINK_READY",
                        "email", properties.getReceipt().getResendApiKey().isBlank() ? "NOT_CONFIGURED" : "READY",
                        "whatsappWebLink", waLink
                )
        );
    }
}
