package com.sharecampus.tenant.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.sharecampus.common.core.exception.BizException;
import com.sharecampus.common.core.exception.ErrorCode;
import com.sharecampus.common.security.UserContext;
import com.sharecampus.tenant.entity.Tenant;
import com.sharecampus.tenant.entity.TenantPackage;
import com.sharecampus.tenant.feign.OrderFeignClient;
import com.sharecampus.tenant.mapper.TenantMapper;
import com.sharecampus.tenant.mapper.TenantPackageMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class TenantService {

    private final TenantMapper tenantMapper;
    private final TenantPackageMapper packageMapper;
    private final OrderFeignClient orderFeignClient;
    private final com.sharecampus.tenant.feign.FileUsageClient fileUsageClient;

    /** 学校注册 */
    public void register(Tenant tenant) {
        tenant.setId(cn.hutool.core.util.IdUtil.getSnowflake().nextId());
        tenant.setExpireTime(null);
        tenant.setStatus(0); // 待审核
        tenantMapper.insert(tenant);
        log.info("租户注册: name={}", tenant.getName());
    }

    /** 获取当前租户信息 */
    public Tenant current(Long tenantId) {
        Tenant tenant = tenantMapper.selectById(tenantId);
        if (tenant == null) throw new BizException(ErrorCode.TENANT_NOT_FOUND);
        return tenant;
    }

    /** 审核通过 */
    public void audit(Long id, boolean approved) {
        requirePlatformAdmin();
        Tenant tenant = tenantMapper.selectById(id);
        if (tenant == null) throw new BizException(ErrorCode.TENANT_NOT_FOUND);
        tenant.setStatus(approved ? 1 : 4);
        if (approved) tenant.setExpireTime(LocalDate.now().plusYears(1));
        tenantMapper.updateById(tenant);
        log.info("租户审核: id={}, status={}", id, tenant.getStatus());
    }

    /** 租户列表（超管） */
    public List<Tenant> listAll() {
        requirePlatformAdmin();
        return tenantMapper.selectList(new LambdaQueryWrapper<Tenant>().orderByDesc(Tenant::getCreateTime));
    }

    /** 套餐列表 */
    public List<TenantPackage> listPackages() {
        return packageMapper.selectList(null);
    }

    /** 租户用量概览（Feign 查 order-service 获取今日订单量） */
    public java.util.Map<String, Object> getUsage(Long tenantId) {
        com.sharecampus.common.security.AccessGuard.requireRole("ADMIN");
        long currentTenant = com.sharecampus.common.security.AccessGuard.tenantId();
        if (currentTenant != 0 && !java.util.Objects.equals(tenantId, currentTenant)) throw new BizException(ErrorCode.FORBIDDEN);
        var result = orderFeignClient.tenantTodayOrders(tenantId);
        if (result.getCode() != 200 || result.getData() == null) throw new BizException(ErrorCode.INTERNAL_ERROR);
        var files = fileUsageClient.usage(tenantId);
        if (files == null || files.getCode() != 200 || files.getData() == null) throw new BizException(ErrorCode.INTERNAL_ERROR);
        var usage = new java.util.HashMap<String, Object>(files.getData());
        usage.put("tenantId", tenantId);
        usage.put("todayOrders", result.getData());
        return usage;
    }

    public void requireActive(Long tenantId) {
        if (tenantId == null || tenantId == 0L) return;
        Tenant tenant = current(tenantId);
        if (tenant.getStatus() == null || !java.util.List.of(1, 2).contains(tenant.getStatus()) || tenant.getExpireTime() == null
                || tenant.getExpireTime().isBefore(LocalDate.now())) throw new BizException(ErrorCode.TENANT_EXPIRED);
    }

    public java.util.Map<String, Integer> policy(Long tenantId) {
        requireActive(tenantId);
        if (tenantId == null || tenantId == 0L) return java.util.Map.of("maxOrders", Integer.MAX_VALUE, "maxWorkers", Integer.MAX_VALUE, "maxStorageMb", Integer.MAX_VALUE);
        Tenant tenant = current(tenantId);
        TenantPackage plan = tenant.getPackageId() == null ? null : packageMapper.selectById(tenant.getPackageId());
        if (plan == null || !Integer.valueOf(1).equals(plan.getStatus()) || plan.getMaxOrders() == null || plan.getMaxWorkers() == null) {
            throw new BizException(ErrorCode.PARAM_ERROR.getCode(), "请先配置有效租户套餐");
        }
        return java.util.Map.of("maxOrders", plan.getMaxOrders(), "maxWorkers", plan.getMaxWorkers(),
                "maxStorageMb", plan.getMaxStorageMb() == null ? 0 : plan.getMaxStorageMb());
    }

    @org.springframework.transaction.annotation.Transactional
    public void renew(Long id, Long packageId, int months) {
        requirePlatformAdmin();
        if (months < 1 || months > 36) throw new BizException(ErrorCode.PARAM_ERROR);
        TenantPackage plan = packageMapper.selectById(packageId);
        if (plan == null || !Integer.valueOf(1).equals(plan.getStatus())) throw new BizException(ErrorCode.PARAM_ERROR);
        Tenant tenant = tenantMapper.selectOne(new LambdaQueryWrapper<Tenant>().eq(Tenant::getId, id).last("FOR UPDATE"));
        if (tenant == null) throw new BizException(ErrorCode.TENANT_NOT_FOUND);
        LocalDate start = tenant.getExpireTime() != null && tenant.getExpireTime().isAfter(LocalDate.now()) ? tenant.getExpireTime() : LocalDate.now();
        tenant.setPackageId(packageId);
        tenant.setExpireTime(start.plusMonths(months));
        tenant.setStatus(1);
        tenantMapper.updateById(tenant);
    }

    public void requirePlatformAdmin() {
        com.sharecampus.common.security.AccessGuard.requireRole("ADMIN");
        if (com.sharecampus.common.security.AccessGuard.tenantId() != 0) throw new BizException(ErrorCode.FORBIDDEN);
    }

    /** 变更租户状态 */
    public void updateStatus(Long id, Integer status) {
        requirePlatformAdmin();
        Tenant tenant = tenantMapper.selectById(id);
        if (tenant == null) throw new BizException(ErrorCode.TENANT_NOT_FOUND);
        if (status == null || !java.util.List.of(0, 1, 2, 3, 4).contains(status)) throw new BizException(ErrorCode.PARAM_ERROR);
        tenant.setStatus(status);
        tenantMapper.updateById(tenant);
    }
}
