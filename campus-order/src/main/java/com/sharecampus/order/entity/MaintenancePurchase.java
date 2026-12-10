package com.sharecampus.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.sharecampus.common.mybatis.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalDate;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("maintenance_purchase")
public class MaintenancePurchase extends BaseEntity {
    private String requestId;
    private String purchaseNo;
    private Long creatorId;
    private Long supplierId;
    private String supplierCode;
    private String supplierName;
    private Long contractId;
    private String contractNo;
    private String contractTitle;
    private String contractTerms;
    private Integer paymentDays;
    private LocalDate paymentDueOn;
    private LocalDate expectedDeliveryOn;
    private LocalDate requestedDeliveryOn;
    private String note;
    private String status;
    private BigDecimal totalAmount;
    private BigDecimal paidAmount;
    private Long receiverId;
    private LocalDateTime receivedAt;
    private Long cancelledBy;
    private LocalDateTime cancelledAt;
    private String cancelReason;

    public String getPaymentStatus() {
        if (!"RECEIVED".equals(status)) return null;
        if (paidAmount == null) paidAmount = BigDecimal.ZERO;
        if (paidAmount.compareTo(totalAmount) == 0) return "PAID";
        return paidAmount.signum() == 0 ? "UNPAID" : "PARTIAL";
    }
}
