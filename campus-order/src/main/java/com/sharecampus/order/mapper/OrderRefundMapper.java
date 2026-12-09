package com.sharecampus.order.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.sharecampus.order.entity.OrderRefund;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface OrderRefundMapper extends BaseMapper<OrderRefund> {
    @com.baomidou.mybatisplus.annotation.InterceptorIgnore(tenantLine = "true")
    @org.apache.ibatis.annotations.Select("SELECT * FROM t_order_refund WHERE status IN ('AUTO','PROCESSING','FAILED') ORDER BY apply_time LIMIT 100")
    java.util.List<OrderRefund> retryableAllTenants();
}
