package com.sharecampus.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.sharecampus.common.mybatis.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("maintenance_material")
public class MaintenanceMaterial extends BaseEntity {
    private String materialCode;
    private String name;
    private String unit;
    private Integer stockQuantity;
    private String status;
}
