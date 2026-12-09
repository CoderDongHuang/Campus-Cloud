package com.sharecampus.auth.service;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
@Component
@ConditionalOnProperty(name = "campus.sms.provider", havingValue = "mock", matchIfMissing = true)
public class MockSmsCodeChannel implements SmsCodeChannel {
    public Map<String, String> send(String phone, String code) { return Map.of("provider", "mock", "demoCode", code); }
}
