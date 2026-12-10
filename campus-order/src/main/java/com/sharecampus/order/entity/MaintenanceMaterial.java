package com.sharecampus.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.sharecampus.common.mybatis.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;
import java.math.BigDecimal;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("maintenance_material")
public class MaintenanceMaterial extends BaseEntity {
    private String materialCode;
    private String name;
    private String unit;
    private Integer stockQuantity;
    /** 加权平均库存成本，按每单位金额保存。 */
    private BigDecimal averageUnitCost;
    private String status;
}
