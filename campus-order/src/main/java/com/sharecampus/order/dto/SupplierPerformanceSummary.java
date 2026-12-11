package com.sharecampus.order.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.math.RoundingMode;

@Data
public class SupplierPerformanceSummary {
    private long purchaseCount;
    private long openCount;
    private long partialCount;
    private long receivedCount;
    private long cancelledCount;
    private BigDecimal orderedAmount = BigDecimal.ZERO;
    private long acceptedQuantity;
    private long rejectedQuantity;
    private long onTimeEligibleCount;
    private long onTimeCount;
    private long overduePurchaseCount;

    public BigDecimal getAcceptanceRate() {
        long inspected = acceptedQuantity + rejectedQuantity;
        return inspected == 0 ? null : BigDecimal.valueOf(acceptedQuantity)
                .divide(BigDecimal.valueOf(inspected), 4, RoundingMode.HALF_UP);
    }

    public BigDecimal getOnTimeRate() {
        return onTimeEligibleCount == 0 ? null : BigDecimal.valueOf(onTimeCount)
                .divide(BigDecimal.valueOf(onTimeEligibleCount), 4, RoundingMode.HALF_UP);
    }
}
