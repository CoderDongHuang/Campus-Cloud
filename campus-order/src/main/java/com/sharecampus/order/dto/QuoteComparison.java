package com.sharecampus.order.dto;

import com.sharecampus.order.entity.MaintenanceQuote;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

@Data
@EqualsAndHashCode(callSuper = true)
public class QuoteComparison extends MaintenanceQuote {
    private String supplierName;
    private String materialName;
    private String unit;
    private BigDecimal totalAmount;
}
