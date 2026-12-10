package com.sharecampus.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.sharecampus.common.mybatis.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("maintenance_payment_application")
public class MaintenancePaymentApplication extends BaseEntity {
    private Long purchaseId;
    private String requestId;
    private BigDecimal amount;
    private String note;
    private Long applicantId;
    private String status;
    private Long reviewerId;
    private LocalDateTime reviewedAt;
    private String reviewNote;
    private String channel;
    private String channelTradeNo;
    private LocalDateTime paidAt;
    private Long paymentId;
}
