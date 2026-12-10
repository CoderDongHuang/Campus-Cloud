package com.sharecampus.order.mapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.sharecampus.order.entity.MaintenanceRequest;
public interface MaintenanceRequestMapper extends BaseMapper<MaintenanceRequest> {
    @com.baomidou.mybatisplus.annotation.InterceptorIgnore(tenantLine = "true")
    @org.apache.ibatis.annotations.Select("SELECT * FROM maintenance_request WHERE status NOT IN ('COMPLETED','CANCELED','PENDING_QUOTE','PENDING_PAYMENT') AND ((responded_at IS NULL AND response_due_at < NOW()) OR (arrived_at IS NULL AND arrival_due_at < NOW()) OR (resolved_at IS NULL AND resolution_due_at < NOW())) ORDER BY id LIMIT 500")
    java.util.List<MaintenanceRequest> overdueSlaAcrossTenants();
}
