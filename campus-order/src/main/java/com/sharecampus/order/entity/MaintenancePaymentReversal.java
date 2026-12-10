package com.sharecampus.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.sharecampus.common.mybatis.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("maintenance_payment_reversal")
public class MaintenancePaymentReversal extends BaseEntity {
    private Long purchaseId;
    private Long paymentId;
    private String requestId;
    private BigDecimal amount;
    private String returnReference;
    private String reason;
    private Long applicantId;
    private String status;
    private Long reviewerId;
    private LocalDateTime reviewedAt;
    private String reviewNote;
}
