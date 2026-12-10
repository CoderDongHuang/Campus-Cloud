package com.sharecampus.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.sharecampus.common.mybatis.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("maintenance_reminder")
public class MaintenanceReminder extends BaseEntity {
    private Long planId;
    private Long assetId;
    private LocalDate dueOn;
    private String status;
    private Long acknowledgedBy;
    private LocalDateTime acknowledgedAt;
    private LocalDate completedOn;
    private String note;
}
