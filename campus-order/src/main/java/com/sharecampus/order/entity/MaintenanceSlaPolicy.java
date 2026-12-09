package com.sharecampus.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.sharecampus.common.mybatis.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("maintenance_sla_policy")
public class MaintenanceSlaPolicy extends BaseEntity {
    private String priority;
    private Integer responseMinutes;
    private Integer arrivalMinutes;
    private Integer resolutionMinutes;
}
