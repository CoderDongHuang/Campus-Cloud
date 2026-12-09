package com.sharecampus.order.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.sharecampus.order.entity.Order;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Param;
import java.time.LocalDateTime;

import java.util.List;
import java.util.Map;

@Mapper
public interface OrderMapper extends BaseMapper<Order> {

    @com.baomidou.mybatisplus.annotation.InterceptorIgnore(tenantLine = "true")
    @Select("SELECT DISTINCT tenant_id FROM t_order WHERE status = 'COMPLETED'")
    List<Long> completedTenants();

    @com.baomidou.mybatisplus.annotation.InterceptorIgnore(tenantLine = "true")
    @Select("SELECT COUNT(*) FROM t_order WHERE tenant_id = #{tenantId} AND create_time >= #{startTime} AND create_time < #{endTime}")
    Long todayOrderCountForTenant(@Param("tenantId") long tenantId, @Param("startTime") LocalDateTime startTime,
                                  @Param("endTime") LocalDateTime endTime);

    @org.apache.ibatis.annotations.Insert("INSERT INTO tenant_operation_guard (tenant_id, operation_key) VALUES (#{tenantId}, 'ORDER_MONTH') ON DUPLICATE KEY UPDATE operation_key = tenant_operation_guard.operation_key")
    int ensureQuotaGuard(@Param("tenantId") long tenantId);

    @Select("SELECT tenant_id FROM tenant_operation_guard WHERE tenant_id = #{tenantId} AND operation_key = 'ORDER_MONTH' FOR UPDATE")
    Long lockQuotaGuard(@Param("tenantId") long tenantId);

    @Select("SELECT worker_id, COUNT(*) AS order_count FROM t_order WHERE worker_id IS NOT NULL GROUP BY worker_id ORDER BY order_count DESC LIMIT 10")
    List<Map<String, Object>> workerRanking();

    @Select("SELECT COALESCE(SUM(actual_amount), 0) FROM t_order WHERE status = 'COMPLETED' AND complete_time >= #{startTime} AND complete_time < #{endTime}")
    java.math.BigDecimal todayGmv(@Param("startTime") LocalDateTime startTime,
                                  @Param("endTime") LocalDateTime endTime);

    @Select("SELECT DATE_FORMAT(complete_time, '%Y-%m-%d') AS day, COUNT(*) AS orders, COALESCE(SUM(actual_amount), 0) AS gmv "
            + "FROM t_order WHERE status = 'COMPLETED' AND complete_time >= #{startTime} AND complete_time < #{endTime} "
            + "GROUP BY DATE_FORMAT(complete_time, '%Y-%m-%d') ORDER BY day")
    List<Map<String, Object>> completedTrend(@Param("startTime") LocalDateTime startTime,
                                             @Param("endTime") LocalDateTime endTime);

    @Deprecated
    @Override
    default int updateById(Order entity) {
        throw new UnsupportedOperationException(
            "OrderMapper.updateById 被禁用！ShardingSphere 不允许更新分片键（order_id/tenant_id）。"
            + "请使用 LambdaUpdateWrapper 精准更新非分片键字段。"
            + "参考：OrderService.updateStatus()"
        );
    }
}
