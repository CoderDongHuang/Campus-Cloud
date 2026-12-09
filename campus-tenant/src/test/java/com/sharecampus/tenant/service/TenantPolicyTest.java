package com.sharecampus.tenant.service;

import com.sharecampus.common.core.exception.BizException;
import com.sharecampus.common.security.UserContext;
import com.sharecampus.tenant.entity.Tenant;
import com.sharecampus.tenant.entity.TenantPackage;
import com.sharecampus.tenant.feign.OrderFeignClient;
import com.sharecampus.tenant.mapper.TenantMapper;
import com.sharecampus.tenant.mapper.TenantPackageMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import java.time.LocalDate;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class TenantPolicyTest {
    private final TenantMapper tenants = mock(TenantMapper.class);
    private final TenantPackageMapper packages = mock(TenantPackageMapper.class);
    private final OrderFeignClient orders = mock(OrderFeignClient.class);
    private final com.sharecampus.tenant.feign.FileUsageClient files = mock(com.sharecampus.tenant.feign.FileUsageClient.class);
    private final TenantService service = new TenantService(tenants, packages, orders, files);
    @AfterEach void clear() { UserContext.clear(); }

    private void identity(long tenantId) {
        UserContext context = new UserContext();
        context.setUserId(7L);
        context.setTenantId(tenantId);
        context.setUserType("ADMIN");
        UserContext.set(context);
    }
    private Tenant tenant() {
        Tenant tenant = new Tenant();
        tenant.setId(3L);
        tenant.setStatus(1);
        tenant.setPackageId(1L);
        tenant.setExpireTime(LocalDate.now().plusDays(10));
        when(tenants.selectById(3L)).thenReturn(tenant);
        return tenant;
    }
    private TenantPackage plan() {
        TenantPackage plan = new TenantPackage();
        plan.setStatus(1);
        plan.setMaxOrders(100);
        plan.setMaxWorkers(5);
        plan.setMaxStorageMb(100);
        when(packages.selectById(1L)).thenReturn(plan);
        return plan;
    }
    @Test void schoolAdminCannotManageOtherSchools() {
        identity(3L);
        assertThrows(BizException.class, service::listAll);
        assertThrows(BizException.class, () -> service.updateStatus(4L, 1));
        assertThrows(BizException.class, () -> service.renew(4L, 1L, 1));
        verifyNoInteractions(tenants);
    }
    @Test void closedAndExpiredSchoolsCannotCreateBusiness() {
        Tenant tenant = tenant();
        tenant.setStatus(4);
        assertThrows(BizException.class, () -> service.requireActive(3L));
        tenant.setStatus(1);
        tenant.setExpireTime(LocalDate.now().minusDays(1));
        assertThrows(BizException.class, () -> service.requireActive(3L));
    }
    @Test void rejectedSchoolIsClosed() {
        identity(0L);
        Tenant tenant = tenant();
        service.audit(3L, false);
        assertEquals(4, tenant.getStatus());
        assertThrows(BizException.class, () -> service.requireActive(3L));
    }
    @Test void activePlanPublishesLimitsAndRejectsDisabledPlans() {
        tenant();
        TenantPackage plan = plan();
        assertEquals(100, service.policy(3L).get("maxOrders"));
        assertEquals(5, service.policy(3L).get("maxWorkers"));
        assertEquals(100, service.policy(3L).get("maxStorageMb"));
        plan.setStatus(0);
        assertThrows(BizException.class, () -> service.policy(3L));
    }
    @Test void renewalExtendsExistingTermAndRequiresValidMonths() {
        identity(0L);
        Tenant tenant = tenant();
        plan();
        when(tenants.selectOne(any())).thenReturn(tenant);
        LocalDate expected = tenant.getExpireTime().plusMonths(2);
        service.renew(3L, 1L, 2);
        assertEquals(expected, tenant.getExpireTime());
        assertEquals(1, tenant.getStatus());
        assertThrows(BizException.class, () -> service.renew(3L, 1L, 0));
    }

    @Test void usageReturnsMeasuredStorageAndRejectsForeignTenant() {
        identity(3L);
        when(orders.tenantTodayOrders(anyLong())).thenReturn(com.sharecampus.common.core.model.Result.success(2L));
        when(files.usage(anyLong())).thenReturn(com.sharecampus.common.core.model.Result.success(java.util.Map.of("usedBytes", 123L, "storageMeasurement", "MEASURED")));
        assertEquals(123L, service.getUsage(3L).get("usedBytes"));
        assertThrows(BizException.class, () -> service.getUsage(4L));
        identity(0L);
        assertEquals(2L, service.getUsage(4L).get("todayOrders"));
        org.mockito.Mockito.verify(files).usage(4L);
    }
}
