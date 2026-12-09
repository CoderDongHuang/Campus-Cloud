package com.sharecampus.settlement.service;
import java.math.BigDecimal;
/** Real payout adapters must reuse withdrawNo as the provider idempotency key. */
public interface PayoutChannel {
    String name();
    String transfer(String withdrawNo, Long userId, BigDecimal amount);
}
