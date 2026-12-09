package com.sharecampus.user.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.sharecampus.user.entity.WorkerCertification;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface WorkerCertificationMapper extends BaseMapper<WorkerCertification> {
    @org.apache.ibatis.annotations.Insert("INSERT INTO tenant_operation_guard (tenant_id, operation_key) VALUES (#{tenantId}, 'WORKER') ON DUPLICATE KEY UPDATE operation_key = tenant_operation_guard.operation_key")
    int ensureQuotaGuard(@org.apache.ibatis.annotations.Param("tenantId") long tenantId);

    @org.apache.ibatis.annotations.Select("SELECT tenant_id FROM tenant_operation_guard WHERE tenant_id = #{tenantId} AND operation_key = 'WORKER' FOR UPDATE")
    Long lockQuotaGuard(@org.apache.ibatis.annotations.Param("tenantId") long tenantId);

    @org.apache.ibatis.annotations.Select("SELECT COUNT(*) FROM sys_user WHERE user_type = 'WORKER' AND status = 1 AND is_deleted = 0")
    long countWorkers();
    @org.apache.ibatis.annotations.Select("SELECT COUNT(*) FROM sys_user WHERE id = #{userId} AND user_type = 'WORKER' AND status = 1 AND is_deleted = 0")
    long activeWorker(@org.apache.ibatis.annotations.Param("userId") Long userId);

    @org.apache.ibatis.annotations.Update("UPDATE sys_user SET user_type = 'WORKER' WHERE id = #{userId} AND user_type = 'STUDENT' AND status = 1 AND is_deleted = 0")
    int enableWorker(@org.apache.ibatis.annotations.Param("userId") Long userId);
}
