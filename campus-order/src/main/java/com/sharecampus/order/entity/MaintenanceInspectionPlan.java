package com.sharecampus.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.sharecampus.common.mybatis.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("maintenance_inspection_plan")
public class MaintenanceInspectionPlan extends BaseEntity {
    private Long assetId;
    private Long workerId;
    private String title;
    private Integer inspectionIntervalDays;
    private LocalDate nextInspectionOn;
    private String checklist;
    private Integer maintenanceIntervalDays;
    private LocalDate nextMaintenanceOn;
    private String status;
}
