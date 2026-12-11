package com.sharecampus.order.dto;

import lombok.Data;

import java.math.BigDecimal;

@Data
public class SupplierReconciliationSummary {
    private long purchaseCount;
    private BigDecimal totalAmount = BigDecimal.ZERO;
    private BigDecimal paidAmount = BigDecimal.ZERO;
    private BigDecimal remainingAmount = BigDecimal.ZERO;
    private BigDecimal ledgerAmount = BigDecimal.ZERO;
    private long overdueCount;
    private BigDecimal overdueAmount = BigDecimal.ZERO;
    private long differenceCount;
    private BigDecimal differenceAmount = BigDecimal.ZERO;
}
