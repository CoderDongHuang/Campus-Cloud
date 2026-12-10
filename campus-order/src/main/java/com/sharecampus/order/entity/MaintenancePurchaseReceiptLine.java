package com.sharecampus.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.sharecampus.common.mybatis.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("maintenance_purchase_receipt_line")
public class MaintenancePurchaseReceiptLine extends BaseEntity {
    private Long purchaseId;
    private Long receiptId;
    private Long itemId;
    private Long materialId;
    private Integer acceptedQuantity;
    private Integer rejectedQuantity;
}
