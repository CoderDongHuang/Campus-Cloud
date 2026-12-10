package com.sharecampus.order.service;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

@Component
@ConditionalOnProperty(name = "campus.maintenance.payout-provider", havingValue = "mock", matchIfMissing = true)
public class MockSupplierPayoutChannel implements SupplierPayoutChannel {
    @Override public String channelName() { return "mock"; }

    @Override
    public String transfer(String idempotencyKey, String supplierCode, String supplierName,
                           BigDecimal amount, String description) {
        return "MOCK-PAYOUT-" + idempotencyKey;
    }
}
