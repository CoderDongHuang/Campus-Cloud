package com.sharecampus.order.service;

import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.sharecampus.common.core.exception.BizException;
import com.sharecampus.common.core.exception.ErrorCode;
import com.sharecampus.common.mq.MqConstants;
import com.sharecampus.common.mq.MqMessage;
import com.sharecampus.common.mq.MqSender;
import com.sharecampus.common.security.UserContext;
import com.sharecampus.order.OrderIdGenerator;
import com.sharecampus.order.entity.Order;
import com.sharecampus.order.entity.OrderSnapshot;
import com.sharecampus.order.entity.OrderLog;
import com.sharecampus.order.entity.OrderRefund;
import com.sharecampus.order.mapper.OrderLogMapper;
import com.sharecampus.order.mapper.OrderMapper;
import com.sharecampus.order.mapper.OrderRefundMapper;
import com.sharecampus.order.mapper.OrderSnapshotMapper;
import com.sharecampus.order.feign.ProductOrderClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderService {

    private final OrderMapper orderMapper;
    private final OrderSnapshotMapper snapshotMapper;
    private final OrderLogMapper logMapper;
    private final OrderRefundMapper refundMapper;
    private final OrderIdGenerator idGenerator;
    private final StringRedisTemplate redisTemplate;
    private final MqSender mqSender;
    private final ProductOrderClient productOrderClient;

    /** 创建订单 */
    @Transactional
    public Order createOrder(Order order, Long userId, Long tenantId) {
        if (userId == null || order.getSpuId() == null || order.getSkuId() == null) {
            throw new BizException(ErrorCode.PARAM_ERROR);
        }
        Map<String, Object> productData = productOrderClient
                .detail(order.getSpuId(), "campus-cloud-gateway-2026").getData();
        if (productData == null || !(productData.get("skus") instanceof List<?> skus)) {
            throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW);
        }
        Object spuData = productData.get("spu");
        if (!(spuData instanceof Map<?, ?> spu) || !"1".equals(String.valueOf(spu.get("status")))) {
            throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW);
        }
        Map<?, ?> selectedSku = null;
        for (Object sku : skus) {
            if (sku instanceof Map<?, ?> skuData
                    && order.getSkuId().toString().equals(String.valueOf(skuData.get("id")))) {
                selectedSku = skuData;
                break;
            }
        }
        if (selectedSku == null || selectedSku.get("price") == null) {
            throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW);
        }
        BigDecimal price = new BigDecimal(selectedSku.get("price").toString());
        if (selectedSku.get("stock") instanceof Number stock && stock.intValue() <= 0) {
            throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW);
        }
        order.setOriginalAmount(price);
        order.setDiscountAmount(BigDecimal.ZERO);
        order.setActualAmount(price);
        long orderId = idGenerator.nextId();
        String orderNo = idGenerator.nextOrderNo();

        order.setOrderId(orderId);
        order.setTenantId(tenantId);
        order.setOrderNo(orderNo);
        order.setUserId(userId);
        order.setStatus("PENDING_PAY");
        order.setCreateTime(java.time.LocalDateTime.now());
        order.setUpdateTime(java.time.LocalDateTime.now());
        orderMapper.insert(order);

        // 生成快照
        saveSnapshot(order);
        // 缓存
        cacheOrderDetail(order);
        // 延迟消息：15 分钟后取消
        mqSender.sendDelay(MqConstants.ORDER_DELAY_EXCHANGE, "order.delay.close",
                MqMessage.of("order.delay", orderNo), 900000);

        // 通知IM：自动创建订单会话
        mqSender.send(MqConstants.IM_EXCHANGE, MqConstants.IM_SYSTEM_KEY,
                MqMessage.of("order.created", orderNo + ":" + userId + ":订单创建成功:您的订单已创建，等待师傅接单"));
        log.info("订单创建成功: orderNo={}, userId={}", orderNo, userId);
        return order;
    }

    /** 支付 */
    @Transactional
    public void pay(String orderNo) {
        Order order = getByOrderNo(orderNo);
        String from = order.getStatus();
        order.pay();
        order.setUpdateTime(java.time.LocalDateTime.now());
        updateStatus(orderNo, from, order);
        saveLog(order, from, "支付成功");
        redisTemplate.delete("order:detail:" + orderNo);
        // 通知下游：订单创建/支付完成
        mqSender.send(MqConstants.ORDER_EXCHANGE, MqConstants.ORDER_CREATE_KEY,
                MqMessage.of("order.create", orderNo));
        mqSender.send(MqConstants.NOTIFY_EXCHANGE, "notify.inbox",
                MqMessage.of("order.paid", orderNo + ":" + order.getUserId()));
    }

    /** 师傅接单 */
    @Transactional
    public void accept(String orderNo, Long workerId) {
        Order order = getByOrderNo(orderNo);
        String from = order.getStatus();
        order.accept(workerId);
        order.setUpdateTime(java.time.LocalDateTime.now());
        com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Order> uw =
            new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<>();
        uw.eq(Order::getOrderNo, orderNo)
          .eq(Order::getStatus, from)
          .set(Order::getStatus, order.getStatus())
          .set(Order::getWorkerId, workerId)
          .set(Order::getAcceptedTime, order.getAcceptedTime())
          .set(Order::getUpdateTime, order.getUpdateTime());
        ensureUpdated(orderMapper.update(null, uw));
        saveLog(order, from, "师傅接单, workerId=" + workerId);
        redisTemplate.delete("order:detail:" + orderNo);
    }

    /** 完成服务 */
    @Transactional
    public void complete(String orderNo, Long workerId) {
        Order order = getByOrderNo(orderNo);
        if (!workerId.equals(order.getWorkerId())) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }
        String from = order.getStatus();
        order.complete();
        order.setUpdateTime(java.time.LocalDateTime.now());
        updateStatus(orderNo, from, order);
        saveLog(order, from, "服务完成");
        redisTemplate.delete("order:detail:" + orderNo);
        String settleData = order.getOrderId() + ":" + orderNo + ":" +
                (order.getWorkerId() != null ? order.getWorkerId() : "0") + ":" +
                order.getActualAmount() + ":" + (order.getSpuId() != null ? order.getSpuId() : "1");
        mqSender.send(MqConstants.SETTLEMENT_EXCHANGE, MqConstants.SETTLEMENT_SETTLE_KEY,
                MqMessage.of("order.completed", settleData));
        mqSender.send(MqConstants.NOTIFY_EXCHANGE, "notify.inbox",
                MqMessage.of("order.completed", orderNo + ":" + order.getUserId()));
    }

    /** 取消订单 */
    @Transactional
    public void cancel(String orderNo, String reason, Long userId) {
        Order order = getByOrderNo(orderNo);
        requireOrderOwner(order, userId);
        String from = order.getStatus();
        order.cancel(reason);
        order.setUpdateTime(java.time.LocalDateTime.now());
        updateStatus(orderNo, from, order);
        saveLog(order, from, "取消: " + (reason != null ? reason : "用户取消"));
        redisTemplate.delete("order:detail:" + orderNo);
    }

    /** 申请退款 */
    @Transactional
    public void applyRefund(String orderNo, Long userId) {
        Order order = getByOrderNo(orderNo);
        requireOrderOwner(order, userId);
        String fromStatus = order.getStatus();
        order.applyRefund();
        order.setUpdateTime(java.time.LocalDateTime.now());
        updateStatus(orderNo, fromStatus, order);
        // 创建退款单
        OrderRefund refund = new OrderRefund();
        refund.setRefundId(idGenerator.nextId());
        refund.setOrderId(order.getOrderId());
        refund.setTenantId(order.getTenantId());
        refund.setOrderNo(orderNo);
        refund.setUserId(order.getUserId());
        refund.setRefundAmount(order.getActualAmount());
        refund.setReason("用户申请退款");
        refund.setStatus("PENDING");
        refund.setApplyTime(java.time.LocalDateTime.now());
        refundMapper.insert(refund);
        // 记录日志
        saveLog(order, fromStatus, "用户申请退款");
        redisTemplate.delete("order:detail:" + orderNo);
    }

    // ===== 退款审核 =====

    public List<OrderRefund> pendingRefunds() {
        return refundMapper.selectList(
                new LambdaQueryWrapper<OrderRefund>().eq(OrderRefund::getStatus, "PENDING"));
    }

    @Transactional
    public void approveRefund(Long refundId) {
        OrderRefund refund = refundMapper.selectById(refundId);
        if (refund == null || !"PENDING".equals(refund.getStatus())) {
            throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW);
        }
        int changed = refundMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<OrderRefund>()
                .eq(OrderRefund::getRefundId, refundId)
                .eq(OrderRefund::getStatus, "PENDING")
                .set(OrderRefund::getStatus, "APPROVED")
                .set(OrderRefund::getAuditTime, java.time.LocalDateTime.now()));
        ensureUpdated(changed);
        // 更新订单状态为已退款
        Order order = getByOrderNo(refund.getOrderNo());
        String from = order.getStatus();
        order.setStatus("REFUNDED");
        order.setUpdateTime(java.time.LocalDateTime.now());
        updateStatus(refund.getOrderNo(), from, order);
        saveLog(order, from, "退款审核通过");
    }

    // ===== 内部辅助 =====

    /** 记录状态变更日志 */
    private void saveLog(Order order, String fromStatus, String remark) {
        OrderLog log = new OrderLog();
        log.setLogId(idGenerator.nextId());
        log.setOrderId(order.getOrderId());
        log.setTenantId(order.getTenantId());
        log.setOrderNo(order.getOrderNo());
        log.setFromStatus(fromStatus);
        log.setToStatus(order.getStatus());
        log.setOperatorId(UserContext.currentUserId());
        log.setRemark(remark);
        log.setCreateTime(java.time.LocalDateTime.now());
        logMapper.insert(log);
    }

    /** 精准更新状态（避开分片键，避免 ShardingSphere 拒绝） */
    private void updateStatus(String orderNo, String expectedStatus, Order order) {
        com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Order> uw =
            new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<>();
        uw.eq(Order::getOrderNo, orderNo)
          .eq(Order::getStatus, expectedStatus)
          .set(Order::getStatus, order.getStatus())
          .set(Order::getPaidTime, order.getPaidTime())
          .set(Order::getCancelTime, order.getCancelTime())
          .set(Order::getCancelReason, order.getCancelReason())
          .set(Order::getCompleteTime, order.getCompleteTime())
          .set(Order::getUpdateTime, order.getUpdateTime());
        ensureUpdated(orderMapper.update(null, uw));
    }

    private void ensureUpdated(int changed) {
        if (changed == 0) throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW);
    }

    private void requireOrderOwner(Order order, Long userId) {
        if (userId == null || !userId.equals(order.getUserId())) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }
    }

    /** 订单详情（缓存优先） */
    public Map<String, Object> detail(String orderNo, Long userId, String userType) {
        Order order = getByOrderNo(orderNo);
        if (userId == null || (!userId.equals(order.getUserId())
                && !userId.equals(order.getWorkerId())
                && !"ADMIN".equals(userType))) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }
        String cacheKey = "order:detail:" + orderNo;
        String cached = redisTemplate.opsForValue().get(cacheKey);
        if (cached != null) {
            return JSONUtil.toBean(cached, Map.class);
        }
        OrderSnapshot snapshot = getSnapshot(orderNo);
        Map<String, Object> result = new HashMap<>();
        result.put("order", order);
        result.put("snapshot", snapshot != null ? JSONUtil.parseObj(snapshot.getSnapshotData()) : null);
        redisTemplate.opsForValue().set(cacheKey, JSONUtil.toJsonStr(result), Duration.ofMinutes(30));
        return result;
    }

    public Map<String, Object> paymentInfo(String orderNo, Long userId) {
        Order order = getByOrderNo(orderNo);
        requireOrderOwner(order, userId);
        if (!"PENDING_PAY".equals(order.getStatus())) {
            throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW);
        }
        return Map.of("orderId", order.getOrderId(), "orderNo", order.getOrderNo(),
                "amount", order.getActualAmount(), "userId", order.getUserId());
    }

    /** 我的订单列表 */
    public List<Order> myOrders(String status, int page, int size, Long userId) {
        if (userId == null || page < 1 || size < 1 || size > 100) {
            throw new BizException(ErrorCode.PARAM_ERROR);
        }
        LambdaQueryWrapper<Order> wrapper = new LambdaQueryWrapper<Order>()
                .eq(Order::getUserId, userId)
                .eq(status != null && !status.isEmpty(), Order::getStatus, status)
                .orderByDesc(Order::getCreateTime);
        Page<Order> p = new Page<>(page, size);
        return orderMapper.selectPage(p, wrapper).getRecords();
    }

    // ===== 内部方法 =====

    Order getByOrderNo(String orderNo) {
        Order order = orderMapper.selectOne(
                new LambdaQueryWrapper<Order>().eq(Order::getOrderNo, orderNo));
        if (order == null) throw new BizException(ErrorCode.ORDER_NOT_FOUND);
        return order;
    }

    private void saveSnapshot(Order order) {
        OrderSnapshot snapshot = new OrderSnapshot();
        snapshot.setSnapshotId(idGenerator.nextId());
        snapshot.setOrderId(order.getOrderId());
        snapshot.setTenantId(order.getTenantId());
        snapshot.setOrderNo(order.getOrderNo());
        snapshot.setCreateTime(java.time.LocalDateTime.now());
        Map<String, Object> data = new HashMap<>();
        data.put("actualAmount", order.getActualAmount());
        data.put("createTime", order.getCreateTime().toString());
        data.put("skuId", order.getSkuId());
        data.put("spuId", order.getSpuId());
        snapshot.setSnapshotData(JSONUtil.toJsonStr(data));
        snapshotMapper.insert(snapshot);
    }

    private OrderSnapshot getSnapshot(String orderNo) {
        return snapshotMapper.selectOne(
                new LambdaQueryWrapper<OrderSnapshot>().eq(OrderSnapshot::getOrderNo, orderNo));
    }

    private void cacheOrderDetail(Order order) {
        OrderSnapshot snapshot = getSnapshot(order.getOrderNo());
        Map<String, Object> detail = new HashMap<>();
        detail.put("order", order);
        detail.put("snapshot", snapshot != null ? JSONUtil.parseObj(snapshot.getSnapshotData()) : null);
        redisTemplate.opsForValue().set("order:detail:" + order.getOrderNo(),
                JSONUtil.toJsonStr(detail),
                Duration.ofMinutes(30));
    }

    // ===== 定时任务 =====

    /** 每 5 分钟自动取消超时未支付订单 */
    @com.xxl.job.core.handler.annotation.XxlJob("autoCancelTimeoutOrders")
    public void autoCancelTimeoutOrders() {
        log.info("定时任务: 扫描超时订单...");
        java.time.LocalDateTime deadline = java.time.LocalDateTime.now().minusMinutes(15);
        java.util.List<Order> timeoutOrders = orderMapper.selectList(
            new LambdaQueryWrapper<Order>()
                .eq(Order::getStatus, "PENDING_PAY")
                .lt(Order::getCreateTime, deadline)
        );
        for (Order order : timeoutOrders) {
            try {
                cancel(order.getOrderNo(), "超时未支付自动取消", order.getUserId());
                log.info("超时订单自动取消: orderNo={}", order.getOrderNo());
            } catch (Exception e) {
                log.error("自动取消失败: orderNo={}", order.getOrderNo(), e);
            }
        }
        log.info("定时任务完成: 取消 {} 笔超时订单", timeoutOrders.size());
    }

    public java.util.List<java.util.Map<String, Object>> workerRanking() {
        return orderMapper.workerRanking();
    }

    // ===== 统计（给 data-service 调） =====

    public Map<String, Object> todayStats() {
        Long count = orderMapper.selectCount(new LambdaQueryWrapper<Order>()
                .ge(Order::getCreateTime, java.time.LocalDate.now()));
        java.time.LocalDate today = java.time.LocalDate.now();
        BigDecimal gmv = orderMapper.todayGmv(today.atStartOfDay(), today.plusDays(1).atStartOfDay());
        return Map.of("todayOrders", count, "todayGMV", gmv);
    }

    public Map<String, Object> trend(String period) {
        int days = switch (period) {
            case "month" -> 30;
            case "quarter" -> 90;
            default -> 7;
        };
        LocalDateTime end = LocalDateTime.now().plusDays(1).toLocalDate().atStartOfDay();
        LocalDateTime start = end.minusDays(days);
        List<Map<String, Object>> data = orderMapper.completedTrend(start, end);
        return Map.of("period", period, "data", data);
    }
}
