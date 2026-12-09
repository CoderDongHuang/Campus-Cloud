package com.sharecampus.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.sharecampus.common.mybatis.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("maintenance_space")
public class MaintenanceSpace extends BaseEntity {
    private Long parentId;
    private String spaceType;
    private String spaceCode;
    private String name;
    private String locationDesc;
    private String status;
}
