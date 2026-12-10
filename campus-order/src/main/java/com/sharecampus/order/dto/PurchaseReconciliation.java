package com.sharecampus.order.dto;

import com.sharecampus.order.entity.MaintenancePurchase;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

@Data
@EqualsAndHashCode(callSuper = true)
public class PurchaseReconciliation extends MaintenancePurchase {
    private BigDecimal ledgerAmount;
    private boolean overdue;

    public BigDecimal getRemainingAmount() {
        return getTotalAmount().subtract(getPaidAmount());
    }

    public BigDecimal getDifferenceAmount() {
        return getPaidAmount().subtract(ledgerAmount);
    }
}
