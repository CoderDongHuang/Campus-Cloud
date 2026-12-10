package com.sharecampus.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.sharecampus.common.mybatis.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;
import java.time.LocalDate;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("maintenance_contract")
public class MaintenanceContract extends BaseEntity {
    private Long supplierId;
    private String contractNo;
    private String title;
    private LocalDate startsOn;
    private LocalDate endsOn;
    private Integer paymentDays;
    private String terms;
    private String status;
}
