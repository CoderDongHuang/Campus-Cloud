package com.sharecampus.order.mapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.sharecampus.order.entity.MaintenanceRequest;
public interface MaintenanceRequestMapper extends BaseMapper<MaintenanceRequest> {
    @com.baomidou.mybatisplus.annotation.InterceptorIgnore(tenantLine = "true")
    @org.apache.ibatis.annotations.Select("SELECT * FROM maintenance_request WHERE is_deleted=0 AND status NOT IN ('COMPLETED','CANCELED','PENDING_QUOTE','PENDING_PAYMENT') AND ((escalation_level < 1 AND responded_at IS NULL AND response_due_at < #{now}) OR (escalation_level < 2 AND arrived_at IS NULL AND arrival_due_at < #{now}) OR (escalation_level < 3 AND resolved_at IS NULL AND resolution_due_at < #{now})) ORDER BY id LIMIT 500")
    java.util.List<MaintenanceRequest> overdueSlaAcrossTenants(@org.apache.ibatis.annotations.Param("now") java.time.LocalDateTime now);
}
