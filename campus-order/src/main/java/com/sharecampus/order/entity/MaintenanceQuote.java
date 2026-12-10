package com.sharecampus.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.sharecampus.common.mybatis.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("maintenance_quote")
public class MaintenanceQuote extends BaseEntity {
    private Long supplierId;
    private Long materialId;
    private String quoteNo;
    private BigDecimal unitPrice;
    private Integer minQuantity;
    private Integer leadDays;
    private LocalDate validFrom;
    private LocalDate validUntil;
    private String status;
    private String note;
}
