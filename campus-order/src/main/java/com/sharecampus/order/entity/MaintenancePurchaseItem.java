package com.sharecampus.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.sharecampus.common.mybatis.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;
import java.math.BigDecimal;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("maintenance_purchase_item")
public class MaintenancePurchaseItem extends BaseEntity {
    private Long purchaseId;
    private Long materialId;
    private String materialCode;
    private String materialName;
    private String unit;
    private Integer quantity;
    private Integer receivedQuantity;
    private Integer rejectedQuantity;
    private Long quoteId;
    private String quoteNo;
    private Integer quoteLeadDays;
    private BigDecimal unitPrice;
    private BigDecimal lineAmount;
    private String stockOperationId;
}
