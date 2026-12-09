package com.sharecampus.product.entity;
import com.baomidou.mybatisplus.annotation.TableName;
import com.sharecampus.common.mybatis.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;
import java.time.LocalDateTime;
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("service_reservation")
public class ServiceReservation extends BaseEntity {
    private String orderNo;
    private Long skuId;
    private java.math.BigDecimal unitPrice;
    private LocalDateTime slotTime;
    private String status;
}
