package com.sharecampus.notify.service;

import com.sharecampus.notify.entity.MessageRecord;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name="campus.notify.provider", havingValue="mock", matchIfMissing=true)
public class MockNotificationChannel implements NotificationChannel {
    @Override public String type() { return "SMS_MOCK"; }
    @Override public String send(MessageRecord record) { return "MOCK-" + record.getId(); }
}
