package com.sharecampus.product.mapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.sharecampus.product.entity.ServiceReservation;
import org.apache.ibatis.annotations.Mapper;
@Mapper
public interface ServiceReservationMapper extends BaseMapper<ServiceReservation> {
    @com.baomidou.mybatisplus.annotation.InterceptorIgnore(tenantLine = "true")
    @org.apache.ibatis.annotations.Select("SELECT * FROM service_reservation WHERE status = 'HELD' AND create_time < DATE_SUB(NOW(), INTERVAL 20 MINUTE) ORDER BY create_time LIMIT 100")
    java.util.List<ServiceReservation> staleHolds();}
