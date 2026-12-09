package com.sharecampus.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.sharecampus.common.mybatis.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("aftercare_log")
public class AftercareLog extends BaseEntity {
    private Long caseId;
    private Long operatorId;
    private String status;
    private String remark;
}
