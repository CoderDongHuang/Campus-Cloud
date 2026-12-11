package com.sharecampus.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.sharecampus.common.mybatis.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("maintenance_request")
public class MaintenanceRequest extends BaseEntity {
    private String requestNo;
    private String requestId;
    private Long userId;
    private Long spaceId;
    private Long assetId;
    private Long workerId;
    private String contactName;
    private String contactPhone;
    private LocalDateTime scheduledStartAt;
    private LocalDateTime scheduledEndAt;
    private String requiredSkill;
    private String title;
    private String description;
    private String priority;
    private String payer;
    private BigDecimal feeAmount;
    private String paymentStatus;
    private String status;
    private LocalDateTime responseDueAt;
    private LocalDateTime arrivalDueAt;
    private LocalDateTime resolutionDueAt;
    private LocalDateTime respondedAt;
    private LocalDateTime arrivedAt;
    private LocalDateTime resolvedAt;
    private String slaState;
    private Integer escalationLevel;
    private String checkinNote;
    private String checkinPhoto;
    private String resultText;
    private String beforePhotos;
    private String afterPhotos;
    private Integer laborMinutes;
}
