package com.sharecampus.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.sharecampus.common.mybatis.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;
import java.time.LocalDateTime;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("maintenance_worker_skill")
public class MaintenanceWorkerSkill extends BaseEntity {
    private Long workerId;
    private String skillCode;
    private String status;
    private Long reviewedBy;
    private LocalDateTime reviewedAt;
    private String reviewNote;
}
