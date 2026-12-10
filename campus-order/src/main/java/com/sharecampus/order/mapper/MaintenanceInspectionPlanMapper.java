package com.sharecampus.order.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.sharecampus.order.entity.MaintenanceInspectionPlan;

public interface MaintenanceInspectionPlanMapper extends BaseMapper<MaintenanceInspectionPlan> {
    @com.baomidou.mybatisplus.annotation.InterceptorIgnore(tenantLine = "true")
    @org.apache.ibatis.annotations.Select("SELECT p.* FROM maintenance_inspection_plan p WHERE p.is_deleted=0 AND p.status='ACTIVE' AND (p.next_inspection_on <= #{today} OR (p.next_maintenance_on <= #{reminderThrough} AND NOT EXISTS (SELECT 1 FROM maintenance_reminder r WHERE r.tenant_id=p.tenant_id AND r.plan_id=p.id AND r.due_on=p.next_maintenance_on AND r.is_deleted=0))) ORDER BY p.id LIMIT 500")
    java.util.List<MaintenanceInspectionPlan> dueAcrossTenants(
            @org.apache.ibatis.annotations.Param("today") java.time.LocalDate today,
            @org.apache.ibatis.annotations.Param("reminderThrough") java.time.LocalDate reminderThrough);
}
