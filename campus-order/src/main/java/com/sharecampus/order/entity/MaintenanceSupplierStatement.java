package com.sharecampus.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.sharecampus.common.mybatis.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("maintenance_supplier_statement")
public class MaintenanceSupplierStatement extends BaseEntity {
    private Long supplierId;
    private String supplierCode;
    private String supplierName;
    private LocalDate periodStart;
    private LocalDate periodEnd;
    private Integer purchaseCount;
    private BigDecimal purchaseAmount;
    private BigDecimal paymentAmount;
    private BigDecimal reversalAmount;
    private BigDecimal remainingAmount;
    private Long archivedBy;
}
