package com.sharecampus.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.sharecampus.common.mybatis.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;
import java.math.BigDecimal;
import java.time.LocalDateTime;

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
    private String note;
    private String status;
    private BigDecimal totalAmount;
    private Long receiverId;
    private LocalDateTime receivedAt;
    private Long cancelledBy;
    private LocalDateTime cancelledAt;
    private String cancelReason;
}
