package com.sharecampus.settlement.service;
import java.math.BigDecimal;
import org.springframework.stereotype.Component;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
@Component
@ConditionalOnProperty(name = "campus.payout.provider", havingValue = "mock", matchIfMissing = true)
public class MockPayoutChannel implements PayoutChannel {
    public String name() { return "MOCK"; }
    public String transfer(String withdrawNo, Long userId, BigDecimal amount) { return "MOCK-" + withdrawNo; }
}
