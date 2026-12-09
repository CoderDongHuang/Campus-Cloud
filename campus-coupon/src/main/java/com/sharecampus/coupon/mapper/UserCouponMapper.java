package com.sharecampus.coupon.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.sharecampus.coupon.entity.UserCoupon;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface UserCouponMapper extends BaseMapper<UserCoupon> {
    @com.baomidou.mybatisplus.annotation.InterceptorIgnore(tenantLine = "true")
    @org.apache.ibatis.annotations.Select("SELECT * FROM user_coupon WHERE status = 'LOCKED' AND locked_time < DATE_SUB(NOW(), INTERVAL 20 MINUTE) ORDER BY locked_time LIMIT 100")
    java.util.List<UserCoupon> staleHolds();}
