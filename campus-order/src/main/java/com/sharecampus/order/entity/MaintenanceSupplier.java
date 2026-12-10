package com.sharecampus.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.sharecampus.common.mybatis.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("maintenance_supplier")
public class MaintenanceSupplier extends BaseEntity {
    private String supplierCode;
    private String name;
    private String contactName;
    private String contactPhone;
    private String serviceScope;
    private String status;
}
