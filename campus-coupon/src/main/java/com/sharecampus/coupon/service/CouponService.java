package com.sharecampus.coupon.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.sharecampus.coupon.entity.CouponTemplate;
import com.sharecampus.coupon.entity.CouponUseLog;
import com.sharecampus.coupon.entity.UserCoupon;
import com.sharecampus.coupon.mapper.CouponTemplateMapper;
import com.sharecampus.coupon.mapper.CouponUseLogMapper;
import com.sharecampus.coupon.mapper.UserCouponMapper;
import com.sharecampus.common.core.exception.BizException;
import com.sharecampus.common.core.exception.ErrorCode;
import com.sharecampus.common.security.AccessGuard;
import com.sharecampus.common.mq.MqMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class CouponService {

    private final CouponTemplateMapper templateMapper;
    private final UserCouponMapper userCouponMapper;
    private final StringRedisTemplate redisTemplate;
    private final com.sharecampus.common.mq.MqSender mqSender;

    // ===== 券模板管理 =====

    public void createTemplate(CouponTemplate template) {
        AccessGuard.requireRole("ADMIN");
        if (template.getType() == null) template.setType("FULL_REDUCTION");
        if (template.getGrabType() == null) template.setGrabType("RECEIVE");
        if (template.getUseThreshold() == null) template.setUseThreshold(BigDecimal.ZERO);
        if (template.getStatus() == null) template.setStatus(1);
        if (template.getName() == null || template.getName().isBlank() || template.getName().length() > 100
                || !List.of("FULL_REDUCTION", "DISCOUNT", "DIRECT_REDUCTION").contains(template.getType())
                || !List.of("GRAB", "SEND", "RECEIVE").contains(template.getGrabType())
                || template.getDiscountValue() == null || template.getDiscountValue().signum() <= 0
                || template.getDiscountValue().scale() > 2
                || "DISCOUNT".equals(template.getType()) && template.getDiscountValue().compareTo(BigDecimal.TEN) > 0
                || template.getUseThreshold().signum() < 0 || template.getUseThreshold().scale() > 2
                || template.getTotalStock() == null || template.getTotalStock() < 1
                || template.getValidDays() == null || template.getValidDays() < 1
                || !List.of(0, 1).contains(template.getStatus())
                || template.getGrabStartTime() != null && template.getGrabEndTime() != null
                    && !template.getGrabEndTime().isAfter(template.getGrabStartTime())) {
            throw new BizException(ErrorCode.PARAM_ERROR);
        }
        template.setId(null);
        template.setTenantId(AccessGuard.tenantId());
        template.setCreateTime(null);
        template.setUpdateTime(null);
        template.setIsDeleted(0);
        template.setUserLimit(1);
        templateMapper.insert(template);
    }

    public List<CouponTemplate> listTemplates() {
        return templateMapper.selectList(new LambdaQueryWrapper<CouponTemplate>()
                .eq(CouponTemplate::getStatus, 1));
    }

    // ===== 异步落库消费者 =====

    @Transactional
    public void handleGrabSuccess(Long templateId, Long userId) {
        CouponTemplate template = templateMapper.selectOne(new LambdaQueryWrapper<CouponTemplate>().eq(CouponTemplate::getId, templateId).last("FOR UPDATE"));
        if (template == null) throw new BizException(ErrorCode.COUPON_STOCK_ZERO);

        // 在模板行锁内先检查重复投递，库存耗尽后重试仍保持幂等。
        Long count = userCouponMapper.selectCount(new LambdaQueryWrapper<UserCoupon>()
                .eq(UserCoupon::getTemplateId, templateId)
                .eq(UserCoupon::getUserId, userId));
        if (count > 0) return;

        if (template == null || !Integer.valueOf(1).equals(template.getStatus())
                || template.getTotalStock() == null || template.getTotalStock() <= 0
                || template.getGrabStartTime() != null && template.getGrabStartTime().isAfter(LocalDateTime.now())
                || template.getGrabEndTime() != null && template.getGrabEndTime().isBefore(LocalDateTime.now())) {
            throw new com.sharecampus.common.core.exception.BizException(com.sharecampus.common.core.exception.ErrorCode.COUPON_STOCK_ZERO);
        }

        // 扣 MySQL 库存
        if (templateMapper.decrStock(templateId) == 0) throw new com.sharecampus.common.core.exception.BizException(
                com.sharecampus.common.core.exception.ErrorCode.COUPON_STOCK_ZERO);

        // 发券
        UserCoupon coupon = new UserCoupon();
        coupon.setTemplateId(templateId);
        coupon.setUserId(userId);
        coupon.setStatus("UNUSED");
        coupon.setDiscountValue(template.getDiscountValue());
        coupon.setUseThreshold(template.getUseThreshold());
        coupon.setExpireTime(LocalDateTime.now().plusDays(template.getValidDays()));
        userCouponMapper.insert(coupon);
        mqSender.send(com.sharecampus.common.mq.MqConstants.IM_EXCHANGE, com.sharecampus.common.mq.MqConstants.IM_SYSTEM_KEY,
                MqMessage.of("coupon.received", "coupon-" + coupon.getId() + ":" + userId + ":优惠券到账:"
                        + template.getName() + "，有效期至 " + coupon.getExpireTime().toLocalDate()));
    }

    // ===== 批量发券（分布式锁防重） =====

    @Transactional
    public void batchSend(Long templateId, List<Long> userIds) {
        for (Long userId : userIds) handleGrabSuccess(templateId, userId);
    }

    // ===== 定时任务 =====

    /** 每天凌晨 2 点清理过期优惠券 */
    @com.xxl.job.core.handler.annotation.XxlJob("expireOverdueCoupons")
    public void expireOverdueCoupons() {
        log.info("定时任务: 清理过期优惠券...");
        java.util.List<UserCoupon> expiredCoupons = userCouponMapper.selectList(
            new LambdaQueryWrapper<UserCoupon>()
                .eq(UserCoupon::getStatus, "UNUSED")
                .lt(UserCoupon::getExpireTime, java.time.LocalDateTime.now())
        );
        for (UserCoupon coupon : expiredCoupons) {
            coupon.setStatus("EXPIRED");
            userCouponMapper.updateById(coupon);
        }
        log.info("定时任务完成: {} 张券已过期", expiredCoupons.size());
    }

    // ===== 券核销 =====

    private final CouponUseLogMapper useLogMapper;

    @Transactional
    public BigDecimal lockForOrder(Long couponId, String orderNo, Long userId, BigDecimal total) {
        UserCoupon coupon = userCouponMapper.selectOne(new LambdaQueryWrapper<UserCoupon>()
                .eq(UserCoupon::getId, couponId).last("FOR UPDATE"));
        if (coupon == null || !userId.equals(coupon.getUserId()) || coupon.getExpireTime() == null
                || !coupon.getExpireTime().isAfter(LocalDateTime.now())
                || !"UNUSED".equals(coupon.getStatus()) && !("LOCKED".equals(coupon.getStatus()) && orderNo.equals(coupon.getUsedOrderNo()))
                || total.compareTo(coupon.getUseThreshold() == null ? BigDecimal.ZERO : coupon.getUseThreshold()) < 0) {
            throw new com.sharecampus.common.core.exception.BizException(com.sharecampus.common.core.exception.ErrorCode.COUPON_NOT_MATCH);
        }
        CouponTemplate template = templateMapper.selectById(coupon.getTemplateId());
        if (template == null) throw new com.sharecampus.common.core.exception.BizException(com.sharecampus.common.core.exception.ErrorCode.COUPON_NOT_MATCH);
        BigDecimal discount = coupon.getDiscountValue();
        if ("DISCOUNT".equals(template.getType())) {
            if (discount == null || discount.signum() < 0 || discount.compareTo(BigDecimal.TEN) > 0) {
                throw new com.sharecampus.common.core.exception.BizException(com.sharecampus.common.core.exception.ErrorCode.COUPON_NOT_MATCH);
            }
            discount = total.multiply(BigDecimal.ONE.subtract(discount.movePointLeft(1)));
        }
        if (discount == null || discount.signum() < 0) throw new com.sharecampus.common.core.exception.BizException(
                com.sharecampus.common.core.exception.ErrorCode.COUPON_NOT_MATCH);
        coupon.setStatus("LOCKED");
        coupon.setLockedTime(LocalDateTime.now());
        coupon.setUsedOrderNo(orderNo);
        userCouponMapper.updateById(coupon);
        return discount.min(total).setScale(2, java.math.RoundingMode.HALF_UP);
    }

    @Transactional
    public void releaseOrder(String orderNo) { transitionOrder(orderNo, false); }

    private void transitionOrder(String orderNo, boolean paid) {
        UserCoupon coupon = userCouponMapper.selectOne(new LambdaQueryWrapper<UserCoupon>()
                .eq(UserCoupon::getUsedOrderNo, orderNo).last("FOR UPDATE"));
        if (coupon == null) return;
        if (!"LOCKED".equals(coupon.getStatus()) && (paid || !"USED".equals(coupon.getStatus()))) return;
        String nextStatus = paid ? "USED" : coupon.getExpireTime().isAfter(LocalDateTime.now()) ? "UNUSED" : "EXPIRED";
        var update = new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<UserCoupon>()
                .eq(UserCoupon::getId, coupon.getId()).eq(UserCoupon::getStatus, coupon.getStatus())
                .set(UserCoupon::getStatus, nextStatus)
                .set(UserCoupon::getLockedTime, null)
                .set(UserCoupon::getUsedTime, paid ? LocalDateTime.now() : null);
        if (!paid) update.set(UserCoupon::getUsedOrderNo, null);
        userCouponMapper.update(null, update);
        CouponUseLog useLog = new CouponUseLog();
        useLog.setCouponId(coupon.getId());
        useLog.setTenantId(coupon.getTenantId());
        useLog.setTemplateId(coupon.getTemplateId());
        useLog.setUserId(coupon.getUserId());
        useLog.setOrderNo(orderNo);
        useLog.setAction(paid ? "USE" : "RETURN");
        useLog.setCreateTime(LocalDateTime.now());
        useLogMapper.insert(useLog);
    }

    @Transactional
    @org.springframework.amqp.rabbit.annotation.RabbitListener(queues = "order.coupon.resources.queue")
    public void onOrder(MqMessage message) {
        message.withTenant(() -> transitionOrder(message.getData(), "order.resource.paid".equals(message.getType())));
    }

    // ===== 我的优惠券 =====

    public List<UserCoupon> myCoupons(String status) {
        return userCouponMapper.selectList(new LambdaQueryWrapper<UserCoupon>()
                .eq(UserCoupon::getUserId, com.sharecampus.common.security.AccessGuard.userId())
                .eq(status != null, UserCoupon::getStatus, status)
                .orderByDesc(UserCoupon::getCreateTime));
    }
}
