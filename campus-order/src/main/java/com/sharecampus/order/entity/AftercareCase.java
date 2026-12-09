package com.sharecampus.order.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.sharecampus.common.mybatis.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@TableName("aftercare_case")
public class AftercareCase extends BaseEntity {
    private Long orderId;
    private Long activeOrderId;
    private String orderNo;
    private Long userId;
    private Long workerId;
    private String requestId;
    private String type;
    private String reason;
    private String status;
    private String resolution;
    private Integer appealCount;
}
