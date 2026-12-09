package com.sharecampus.file.service;

import com.sharecampus.common.core.exception.BizException;
import com.sharecampus.common.core.exception.ErrorCode;
import com.sharecampus.common.security.AccessGuard;
import com.sharecampus.file.feign.StoragePolicyClient;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.Map;

/** 先持久化预占再写对象。所有租户存储修改按同一行锁串行化。 */
@Service
@RequiredArgsConstructor
public class StorageQuotaService {
    private final JdbcTemplate jdbc;
    private final StoragePolicyClient policy;

    @Transactional
    public void reserve(String objectName, long size) {
        if (size <= 0 || size > 10 * 1024 * 1024) throw new BizException(ErrorCode.PARAM_ERROR);
        long tenant = AccessGuard.tenantId();
        long limit = Long.MAX_VALUE;
        if (tenant != 0) {
            var response = policy.active();
            if (response == null || response.getCode() != 200 || response.getData() == null) throw new BizException(ErrorCode.TENANT_EXPIRED);
            limit = response.getData().getOrDefault("maxStorageMb", 0).longValue() * 1024 * 1024;
        }
        lock(tenant);
        if (jdbc.queryForObject("SELECT COUNT(*) FROM stored_object WHERE object_name=?", Long.class, objectName) > 0) {
            throw new BizException(ErrorCode.PARAM_ERROR.getCode(), "文件名称已使用，请生成新的文件名");
        }
        long used = jdbc.queryForObject("SELECT COALESCE(SUM(size_bytes),0) FROM stored_object WHERE tenant_id=?", Long.class, tenant);
        if (size > limit || used > limit - size) throw new BizException(ErrorCode.PARAM_ERROR.getCode(), "存储套餐额度已用完");
        jdbc.update("INSERT INTO stored_object (object_name,tenant_id,user_id,size_bytes,status) VALUES (?,?,?,?,'PENDING')",
                objectName, tenant, AccessGuard.userId(), size);
    }

    @Transactional
    public void complete(String objectName, long actualSize) {
        long tenant = AccessGuard.tenantId();
        lock(tenant);
        var rows = jdbc.queryForList("SELECT size_bytes FROM stored_object WHERE object_name=? AND tenant_id=?", objectName, tenant);
        if (rows.isEmpty() || ((Number) rows.get(0).get("size_bytes")).longValue() != actualSize) {
            throw new BizException(ErrorCode.PARAM_ERROR.getCode(), "实际文件大小与预占不一致");
        }
        jdbc.update("UPDATE stored_object SET status='READY' WHERE object_name=? AND tenant_id=?", objectName, tenant);
    }

    @Transactional
    public void release(String objectName) {
        long tenant = AccessGuard.tenantId();
        lock(tenant);
        jdbc.update("DELETE FROM stored_object WHERE object_name=? AND tenant_id=?", objectName, tenant);
    }

    @Transactional(rollbackFor = Exception.class)
    public void importExisting(java.util.concurrent.Callable<Map<String, Long>> inventory) throws Exception {
        long tenant = AccessGuard.tenantId();
        lock(tenant);
        if (Boolean.TRUE.equals(jdbc.queryForObject("SELECT inventory_ready FROM storage_guard WHERE tenant_id=?", Boolean.class, tenant))) return;
        var objects = inventory.call();
        objects.forEach((name, size) -> jdbc.update("INSERT IGNORE INTO stored_object (object_name,tenant_id,user_id,size_bytes,status) VALUES (?,?,0,?,'READY')", name, tenant, size));
        jdbc.update("UPDATE storage_guard SET inventory_ready=1 WHERE tenant_id=?", tenant);
    }

    public java.util.List<Map<String, Object>> stale() {
        return jdbc.queryForList("SELECT object_name,tenant_id,user_id,size_bytes FROM stored_object WHERE status='PENDING' AND created_at < ?",
                java.time.LocalDateTime.now().minusMinutes(20));
    }

    public void requireDeletable(String objectName) {
        long active = jdbc.queryForObject("SELECT COUNT(*) FROM stored_object WHERE object_name=? AND tenant_id=? AND user_id=? AND delete_after > ?",
                Long.class, objectName, AccessGuard.tenantId(), AccessGuard.userId(), java.time.LocalDateTime.now());
        if (active > 0) {
            throw new BizException(ErrorCode.PARAM_ERROR.getCode(), "上传凭据有效期间请稍后删除文件");
        }
    }

    public void retainUntilUploadExpires(String objectName) {
        jdbc.update("UPDATE stored_object SET delete_after=? WHERE object_name=? AND tenant_id=? AND user_id=?",
                java.time.LocalDateTime.now().plusMinutes(11), objectName, AccessGuard.tenantId(), AccessGuard.userId());
    }

    public Map<String, Object> usage(long tenant) {
        var values = jdbc.queryForMap("SELECT COALESCE(SUM(CASE WHEN status='READY' THEN size_bytes ELSE 0 END),0) AS usedBytes, "
                + "COALESCE(SUM(CASE WHEN status='PENDING' THEN size_bytes ELSE 0 END),0) AS reservedBytes, COUNT(*) AS objectCount "
                + "FROM stored_object WHERE tenant_id=?", tenant);
        return Map.of("usedBytes", ((Number) values.get("usedBytes")).longValue(),
                "reservedBytes", ((Number) values.get("reservedBytes")).longValue(),
                "objectCount", ((Number) values.get("objectCount")).longValue(), "storageMeasurement", "MEASURED");
    }

    public Map<String, Object> usage() {
        return usage(AccessGuard.tenantId());
    }

    private void lock(long tenant) {
        jdbc.update("INSERT INTO storage_guard (tenant_id) VALUES (?) ON DUPLICATE KEY UPDATE tenant_id=storage_guard.tenant_id", tenant);
        jdbc.queryForObject("SELECT tenant_id FROM storage_guard WHERE tenant_id=? FOR UPDATE", Long.class, tenant);
    }
}
