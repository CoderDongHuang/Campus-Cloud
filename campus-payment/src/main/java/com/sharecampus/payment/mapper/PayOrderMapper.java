package com.sharecampus.payment.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.sharecampus.payment.entity.PayOrder;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface PayOrderMapper extends BaseMapper<PayOrder> {
    @org.apache.ibatis.annotations.Insert("INSERT INTO payment_guard (tenant_id, order_no) VALUES (#{tenantId}, #{orderNo}) ON DUPLICATE KEY UPDATE order_no = payment_guard.order_no")
    int ensureGuard(@org.apache.ibatis.annotations.Param("tenantId") Long tenantId, @org.apache.ibatis.annotations.Param("orderNo") String orderNo);
    @org.apache.ibatis.annotations.Select("SELECT order_no FROM payment_guard WHERE tenant_id = #{tenantId} AND order_no = #{orderNo} FOR UPDATE")
    String lockGuard(@org.apache.ibatis.annotations.Param("tenantId") Long tenantId, @org.apache.ibatis.annotations.Param("orderNo") String orderNo);}
