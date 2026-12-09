package com.sharecampus.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.sharecampus.common.mybatis.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("maintenance_log")
public class MaintenanceLog extends BaseEntity {
    private Long requestId;
    private Long actorId;
    private String action;
    private String fromStatus;
    private String toStatus;
    private String detail;
}
