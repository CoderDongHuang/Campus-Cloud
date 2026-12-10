package com.sharecampus.notify.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sharecampus.common.security.SchoolAdapterClient;
import com.sharecampus.notify.entity.MessageRecord;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import java.util.Map;

@Component
@ConditionalOnProperty(name="campus.notify.provider", havingValue="campus")
public class CampusNotificationChannel implements NotificationChannel {
    private final SchoolAdapterClient adapter;

    public CampusNotificationChannel(ObjectMapper json,
            @Value("${campus.notify.campus.base-url}") String baseUrl,
            @Value("${campus.notify.campus.hmac-secret}") String secret) {
        adapter = new SchoolAdapterClient(baseUrl, secret, json);
    }

    @Override public String type() { return "CAMPUS"; }

    @Override
    public String send(MessageRecord record) {
        var result = adapter.post("/messages", "message:send:" + record.getTenantId(), Map.of(
                "tenantId", record.getTenantId(), "userId", record.getUserId(),
                "eventKey", record.getEventKey(), "title", record.getTitle(), "content", record.getContent()));
        if (!"DELIVERED".equals(result.path("status").asText()) || !result.path("receiptId").isTextual()
                || result.path("receiptId").asText().isBlank() || result.path("receiptId").asText().length() > 200) {
            throw new IllegalStateException("校园消息平台未确认送达");
        }
        return result.path("receiptId").asText();
    }
}
