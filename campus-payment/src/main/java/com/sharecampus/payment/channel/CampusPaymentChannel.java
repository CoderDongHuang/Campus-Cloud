package com.sharecampus.payment.channel;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sharecampus.common.security.AccessGuard;
import com.sharecampus.common.security.IntegrationSignature;
import com.sharecampus.common.security.SchoolAdapterClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import java.math.BigDecimal;
import java.net.URI;
import java.util.HashMap;
import java.util.Map;

@Component
@ConditionalOnProperty(name="campus.payment.provider", havingValue="campus")
public class CampusPaymentChannel implements PaymentChannel {
    private final ObjectMapper json;
    private final String secret;
    private final SchoolAdapterClient adapter;

    public CampusPaymentChannel(ObjectMapper json,
            @Value("${campus.payment.campus.base-url}") String baseUrl,
            @Value("${campus.payment.campus.hmac-secret}") String secret) {
        this.json = json;
        this.secret = secret;
        this.adapter = new SchoolAdapterClient(baseUrl, secret, json);
    }

    @Override public String channelName() { return "campus"; }

    @Override
    public String pay(String payOrderNo, BigDecimal amount, String desc) {
        JsonNode response = adapter.post("/payments", scope("create"), Map.of(
                "tenantId", AccessGuard.tenantId(), "userId", AccessGuard.userId(), "payOrderNo", payOrderNo,
                "amount", amount.toPlainString(), "currency", "CNY", "description", desc));
        return required(response, "tradeNo");
    }

    @Override
    public String query(String tradeNo) {
        return required(queryPayment(tradeNo), "status");
    }

    private JsonNode queryPayment(String tradeNo) {
        return adapter.post("/payments/query", scope("query"), Map.of("tenantId", AccessGuard.tenantId(), "tradeNo", tradeNo));
    }

    @Override
    public Map<String, String> launch(String tradeNo) {
        String url = required(queryPayment(tradeNo), "checkoutUrl");
        URI uri = URI.create(url);
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null) throw new IllegalStateException("校园支付跳转地址无效");
        return Map.of("checkoutUrl", url);
    }

    @Override
    public String refund(String tradeNo, BigDecimal amount, BigDecimal total, String reason) {
        throw new IllegalStateException("校园退款需要稳定退款编号");
    }

    @Override
    public String refundWithId(String refundNo, String tradeNo, BigDecimal amount, BigDecimal total, String reason) {
        JsonNode response = adapter.post("/refunds", scope("refund"), Map.of("tenantId", AccessGuard.tenantId(),
                "refundNo", refundNo, "tradeNo", tradeNo, "amount", amount.toPlainString(),
                "totalAmount", total.toPlainString(), "currency", "CNY", "reason", reason == null ? "" : reason));
        return required(response, "refundNo");
    }

    @Override
    public String queryRefund(String refundNo) {
        return required(adapter.post("/refunds/query", scope("refund-query"),
                Map.of("tenantId", AccessGuard.tenantId(), "refundNo", refundNo)), "status");
    }

    @Override
    public Map<String, String> parseCallback(String body, String timestamp, String nonce, String signature) {
        IntegrationSignature.verify(secret, "payment:notify", timestamp, nonce, body, signature);
        try {
            Map<String, String> params = new HashMap<>(json.readValue(body, new TypeReference<Map<String, String>>() {}));
            params.put("_body", body);
            params.put("_timestamp", timestamp);
            params.put("_nonce", nonce);
            params.put("_signature", signature);
            return params;
        } catch (java.io.IOException e) {
            throw new IllegalArgumentException("校园支付回调格式无效", e);
        }
    }

    @Override
    public boolean verifyCallback(Map<String, String> params) {
        Map<String, String> signed = parseCallback(params.get("_body"), params.get("_timestamp"), params.get("_nonce"), params.get("_signature"));
        return signed.equals(params) && "CNY".equals(params.get("currency"));
    }

    private String scope(String operation) { return "payment:" + operation + ":" + AccessGuard.tenantId(); }

    private String required(JsonNode response, String name) {
        if (!response.path(name).isTextual() || response.path(name).asText().isBlank()) throw new IllegalStateException("校园支付响应缺少" + name);
        return response.path(name).asText();
    }
}
