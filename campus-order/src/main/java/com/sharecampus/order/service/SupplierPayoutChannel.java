package com.sharecampus.order.service;

import java.math.BigDecimal;

public interface SupplierPayoutChannel {
    String channelName();
    String transfer(String idempotencyKey, String supplierCode, String supplierName, BigDecimal amount, String description);
}
