package com.sharecampus.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.sharecampus.common.mybatis.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("maintenance_purchase_receipt")
public class MaintenancePurchaseReceipt extends BaseEntity {
    private Long purchaseId;
    private String requestId;
    private Long receiverId;
    private String note;
}
