package com.sharecampus.user.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.sharecampus.common.core.exception.BizException;
import com.sharecampus.common.core.exception.ErrorCode;
import com.sharecampus.user.entity.UserAddress;
import com.sharecampus.user.entity.WorkerCertification;
import com.sharecampus.user.mapper.UserAddressMapper;
import com.sharecampus.user.mapper.WorkerCertificationMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class UserService {
    private final com.sharecampus.user.feign.TenantPolicyClient tenantPolicyClient;

    private final UserAddressMapper addressMapper;
    private final WorkerCertificationMapper certMapper;

    // ==================== 地址管理 ====================

    public List<UserAddress> listAddresses(Long userId) {
        return addressMapper.selectList(
                new LambdaQueryWrapper<UserAddress>()
                        .eq(UserAddress::getUserId, userId)
                        .orderByDesc(UserAddress::getIsDefault));
    }

    @Transactional
    public void addAddress(UserAddress address, Long userId) {
        address.setId(null);
        address.setTenantId(com.sharecampus.common.security.AccessGuard.tenantId());
        address.setIsDeleted(0);
        address.setUserId(userId);
        if (Integer.valueOf(1).equals(address.getIsDefault())) clearDefaultAddress(userId);
        addressMapper.insert(address);
    }

    @Transactional
    public void updateAddress(UserAddress address, Long userId) {
        requireAddress(address.getId(), userId);
        address.setUserId(userId);
        address.setTenantId(com.sharecampus.common.security.AccessGuard.tenantId());
        address.setIsDeleted(0);
        if (Integer.valueOf(1).equals(address.getIsDefault())) clearDefaultAddress(userId);
        addressMapper.updateById(address);
    }

    public void deleteAddress(Long id, Long userId) {
        requireAddress(id, userId);
        addressMapper.deleteById(id);
    }

    public UserAddress requireAddress(Long id, Long userId) {
        UserAddress address = addressMapper.selectById(id);
        if (userId == null || address == null || !userId.equals(address.getUserId())) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }
        return address;
    }

    @Transactional
    public void setDefault(Long id, Long userId) {
        requireAddress(id, userId);
        clearDefaultAddress(userId);
        UserAddress a = new UserAddress(); a.setId(id); a.setIsDefault(1);
        addressMapper.updateById(a);
    }

    private void clearDefaultAddress(Long userId) {
        LambdaUpdateWrapper<UserAddress> w = new LambdaUpdateWrapper<>();
        w.eq(UserAddress::getUserId, userId).set(UserAddress::getIsDefault, 0);
        addressMapper.update(w);
    }

    public void requireWorker(Long userId) {
        if (userId == null || certMapper.activeWorker(userId) != 1 || certMapper.selectCount(
                new LambdaQueryWrapper<WorkerCertification>().eq(WorkerCertification::getUserId, userId)
                        .eq(WorkerCertification::getStatus, 1)) == 0) throw new BizException(ErrorCode.FORBIDDEN);
    }

    // ==================== 师傅认证 ====================

    public void submitCert(WorkerCertification cert, Long userId) {
        cert.setId(null);
        cert.setTenantId(com.sharecampus.common.security.AccessGuard.tenantId());
        cert.setIsDeleted(0);
        cert.setUserId(userId);
        Long count = certMapper.selectCount(
                new LambdaQueryWrapper<WorkerCertification>()
                        .eq(WorkerCertification::getUserId, userId)
                        .eq(WorkerCertification::getStatus, 0));
        if (count > 0) throw new BizException(ErrorCode.RATE_LIMIT.getCode(), "已有待审核的认证");
        cert.setStatus(0);
        certMapper.insert(cert);
    }

    public WorkerCertification getCertStatus(Long userId) {
        return certMapper.selectOne(
                new LambdaQueryWrapper<WorkerCertification>()
                        .eq(WorkerCertification::getUserId, userId)
                        .orderByDesc(WorkerCertification::getCreateTime)
                        .last("LIMIT 1"));
    }

    public List<WorkerCertification> pendingCertifications() {
        return certMapper.selectList(
                new LambdaQueryWrapper<WorkerCertification>().eq(WorkerCertification::getStatus, 0));
    }

    @Transactional
    public void auditCertification(Long id, Boolean approved, String remark) {
        long tenantId = com.sharecampus.common.security.AccessGuard.tenantId();
        if (tenantId != 0 && Boolean.TRUE.equals(approved)) {
            var policy = tenantPolicyClient.active();
            if (policy.getCode() != 200 || policy.getData() == null) throw new BizException(ErrorCode.TENANT_EXPIRED);
            certMapper.ensureQuotaGuard(tenantId);
            certMapper.lockQuotaGuard(tenantId);
            int limit = policy.getData().getOrDefault("maxWorkers", 0);
            if (limit <= 0 || certMapper.countWorkers() >= limit) throw new BizException(ErrorCode.PARAM_ERROR.getCode(), "师傅套餐额度已用完");
        }
        WorkerCertification cert = certMapper.selectOne(new LambdaQueryWrapper<WorkerCertification>()
                .eq(WorkerCertification::getId, id).last("FOR UPDATE"));
        if (cert == null) throw new BizException(ErrorCode.NOT_FOUND);
        if (!Integer.valueOf(0).equals(cert.getStatus())) throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW);
        if (Boolean.TRUE.equals(approved)) certMapper.enableWorker(cert.getUserId());
        cert.setStatus(Boolean.TRUE.equals(approved) ? 1 : 2);
        cert.setAuditRemark(remark);
        certMapper.updateById(cert);
    }
}
