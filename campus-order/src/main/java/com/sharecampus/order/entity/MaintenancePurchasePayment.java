package com.sharecampus.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.sharecampus.common.mybatis.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("maintenance_purchase_payment")
public class MaintenancePurchasePayment extends BaseEntity {
    private Long purchaseId;
    private String requestId;
    private BigDecimal amount;
    private String paymentReference;
    private String note;
    private Long recorderId;
    private Long applicationId;
    private String channel;
    private String channelTradeNo;
}
