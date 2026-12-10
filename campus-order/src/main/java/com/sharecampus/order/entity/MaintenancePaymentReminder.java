package com.sharecampus.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.sharecampus.common.mybatis.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("maintenance_payment_reminder")
public class MaintenancePaymentReminder extends BaseEntity {
    private Long purchaseId;
    private LocalDate reminderDate;
    private LocalDate paymentDueOn;
    private BigDecimal remainingAmount;
    private String status;
    private LocalDate acknowledgedOn;
}
