package com.sharecampus.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.sharecampus.common.mybatis.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("maintenance_supplier_statement_line")
public class MaintenanceSupplierStatementLine extends BaseEntity {
    private Long statementId;
    private Long purchaseId;
    private String purchaseNo;
    private LocalDate paymentDueOn;
    private BigDecimal purchaseAmount;
    private BigDecimal paidAmount;
    private BigDecimal reversedAmount;
    private BigDecimal remainingAmount;
}
