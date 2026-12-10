package com.sharecampus.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.sharecampus.common.mybatis.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("maintenance_inspection_task")
public class MaintenanceInspectionTask extends BaseEntity {
    private Long planId;
    private Long assetId;
    private Long workerId;
    private LocalDate scheduledOn;
    private String status;
    private String checklistResult;
    private String resultNote;
    private Long completedBy;
    private LocalDateTime completedAt;
    private Boolean abnormal;
    private Long maintenanceRequestId;
}
