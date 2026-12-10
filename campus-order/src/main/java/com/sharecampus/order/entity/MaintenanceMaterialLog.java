package com.sharecampus.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.sharecampus.common.mybatis.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;
import java.math.BigDecimal;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("maintenance_material_log")
public class MaintenanceMaterialLog extends BaseEntity {
    private String operationId;
    private Long materialId;
    private Long requestId;
    private Long actorId;
    private String action;
    private Integer quantity;
    private BigDecimal unitCost;
    private BigDecimal totalCost;
    private String note;
}
