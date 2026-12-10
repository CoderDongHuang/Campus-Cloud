package com.sharecampus.order.dto;

import lombok.Data;

import java.math.BigDecimal;

@Data
public class SupplierReconciliationSummary {
    private long purchaseCount;
    private BigDecimal totalAmount;
    private BigDecimal paidAmount;
    private BigDecimal remainingAmount;
    private BigDecimal ledgerAmount;
    private long overdueCount;
    private BigDecimal overdueAmount;
    private long differenceCount;
    private BigDecimal differenceAmount;
}
