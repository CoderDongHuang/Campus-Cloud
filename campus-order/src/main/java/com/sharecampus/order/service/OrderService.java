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
    @org.springframework.beans.factory.annotation.Value("${campus.gateway.shared-key:${CAMPUS_GATEWAY_SHARED_KEY:campus-cloud-gateway-2026}}")
    private String gatewayKey = "campus-cloud-gateway-2026";
    private final com.sharecampus.order.feign.TenantPolicyClient tenantPolicyClient;

    private final OrderMapper orderMapper;
    private final com.sharecampus.order.mapper.MaintenanceRequestMapper maintenanceRequests;
    private final OrderSnapshotMapper snapshotMapper;
    private final OrderLogMapper logMapper;
    private final OrderRefundMapper refundMapper;
    private final OrderIdGenerator idGenerator;
    private final StringRedisTemplate redisTemplate;
    private final MqSender mqSender;
    private final ProductOrderClient productOrderClient;
    private final com.sharecampus.order.feign.OrderResourceClient resourceClient;
    private final com.sharecampus.order.feign.CouponOrderClient couponClient;
    private final com.sharecampus.order.feign.UserOrderClient userOrderClient;
    private final com.sharecampus.order.feign.PaymentRefundClient paymentRefundClient;

    public List<Long> completedTenants() {
        return orderMapper.completedTenants();
    }

    public List<Map<String, Object>> completedOrders(long afterId) {
        if (afterId < 0) throw new BizException(ErrorCode.PARAM_ERROR);
        return orderMapper.selectList(new LambdaQueryWrapper<Order>()
                .eq(Order::getStatus, "COMPLETED").gt(Order::getOrderId, afterId)
                .orderByAsc(Order::getOrderId).last("LIMIT 100")).stream().map(order -> {
                    Map<String, Object> row = new HashMap<>();
                    row.put("orderId", order.getOrderId());
                    row.put("orderNo", order.getOrderNo());
                    row.put("workerId", order.getWorkerId());
                    row.put("actualAmount", order.getActualAmount());
                    row.put("categoryId", settlementCategory(order.getOrderNo()));
                    return row;
                }).toList();
    }

    private Long settlementCategory(String orderNo) {
        OrderSnapshot snapshot = getSnapshot(orderNo);
        if (snapshot != null) {
            var service = JSONUtil.parseObj(snapshot.getSnapshotData()).getJSONObject("service");
            if (service != null && service.getLong("categoryId") != null) return service.getLong("categoryId");
        }
        return 1L;
    }

    /** 创建订单 */
    @Transactional
    public Order createOrder(Order order, Long userId, Long tenantId) {
        long currentTenant = com.sharecampus.common.security.AccessGuard.tenantId();
        if (!java.util.Objects.equals(tenantId, currentTenant)) throw new BizException(ErrorCode.FORBIDDEN);
        if (currentTenant != 0) {
            var policy = tenantPolicyClient.active();
            if (policy.getCode() != 200 || policy.getData() == null) throw new BizException(ErrorCode.TENANT_EXPIRED);
            orderMapper.ensureQuotaGuard(currentTenant);
            orderMapper.lockQuotaGuard(currentTenant);
            int limit = policy.getData().getOrDefault("maxOrders", 0);
            LocalDateTime month = java.time.LocalDate.now().withDayOfMonth(1).atStartOfDay();
            long used = orderMapper.selectCount(new LambdaQueryWrapper<Order>().ge(Order::getCreateTime, month));
            if (limit <= 0 || used >= limit) throw new BizException(ErrorCode.PARAM_ERROR.getCode(), "本月订单套餐额度已用完");
        }
        if (userId == null || order.getSpuId() == null || order.getSkuId() == null) {
            throw new BizException(ErrorCode.PARAM_ERROR);
        }
        if (order.getAddressId() == null || order.getAppointmentTime() == null
                || !order.getAppointmentTime().isAfter(LocalDateTime.now())
                || order.getAppointmentTime().isAfter(LocalDateTime.now().plusDays(30))) {
            throw new BizException(ErrorCode.PARAM_ERROR);
        }
        var addressResponse = userOrderClient.address(order.getAddressId());
        if (addressResponse.getCode() != 200 || addressResponse.getData() == null) throw new BizException(ErrorCode.FORBIDDEN);
        Map<String, Object> addressData = addressResponse.getData();
        // Only these fields are accepted from a create request.
        Order input = order;
        order = new Order();
        order.setSpuId(input.getSpuId());
        order.setSkuId(input.getSkuId());
        order.setAddressId(input.getAddressId());
        order.setAppointmentTime(input.getAppointmentTime());
        if (input.getServiceRequest() != null && input.getServiceRequest().length() > 1000)
            throw new BizException(ErrorCode.PARAM_ERROR, "服务需求最多 1000 字");
        order.setServiceRequest(input.getServiceRequest() == null ? null : input.getServiceRequest().trim());
        order.setCouponId(input.getCouponId());
        Map<String, Object> productData = productOrderClient
                .detail(order.getSpuId(), gatewayKey).getData();
        if (productData == null || !(productData.get("skus") instanceof List<?> skus)) {
            throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW);
        }
        Object spuData = productData.get("spu");
        if (!(spuData instanceof Map<?, ?> spu) || !"1".equals(String.valueOf(spu.get("status")))) {
            throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW);
        }
        if (List.of("自行车维修", "校园代取", "自定义服务").contains(String.valueOf(spu.get("name")))
                && (order.getServiceRequest() == null || order.getServiceRequest().isBlank()))
            throw new BizException(ErrorCode.PARAM_ERROR, "请填写本次服务需求");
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

        // A rollback releases remote holds. Reconciliation also repairs process-crash orphans.
        org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                new org.springframework.transaction.support.TransactionSynchronization() {
                    @Override public void afterCompletion(int status) {
                        if (status != STATUS_ROLLED_BACK) return;
                        try { resourceClient.release(orderNo); } catch (RuntimeException failure) { log.warn("库存释放等待补偿 {}", orderNo, failure); }
                        try { couponClient.release(orderNo); } catch (RuntimeException failure) { log.warn("优惠券释放等待补偿 {}", orderNo, failure); }
                    }
                });
        var reservation = resourceClient.reserve(Map.of("orderNo", orderNo, "skuId", order.getSkuId().toString(),
                "appointmentTime", order.getAppointmentTime().toString()));
        if (reservation.getCode() != 200 || reservation.getData() == null) throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW);
        price = new BigDecimal(reservation.getData().get("unitPrice").toString());
        order.setOriginalAmount(price);
        if (order.getCouponId() != null) {
            var discount = couponClient.lock(Map.of("couponId", order.getCouponId().toString(), "orderNo", orderNo, "total", price.toPlainString()));
            if (discount.getCode() != 200 || discount.getData() == null) throw new BizException(ErrorCode.COUPON_NOT_MATCH);
            order.setDiscountAmount(discount.getData());
        }
        order.setActualAmount(price.subtract(order.getDiscountAmount()));
        order.setOrderId(orderId);
        order.setTenantId(tenantId);
        order.setOrderNo(orderNo);
        order.setUserId(userId);
        order.setStatus("PENDING_PAY");
        order.setCreateTime(java.time.LocalDateTime.now());
        order.setUpdateTime(java.time.LocalDateTime.now());
        orderMapper.insert(order);

        // 生成快照
        saveSnapshot(order, productData, selectedSku, addressData);
        saveLog(order, null, "订单创建");
        // 延迟消息：15 分钟后取消
        mqSender.sendDelay(MqConstants.ORDER_DELAY_EXCHANGE, "order.delay.close",
                MqMessage.of("order.delay", orderNo), 900000);

        log.info("订单创建成功: orderNo={}, userId={}", orderNo, userId);
        return order;
    }

    /** 支付 */
    @Transactional
    public void pay(String orderNo) {
        Order order = lockOrder(orderNo);
        String from = order.getStatus();
        if (order.getPaidTime() != null || !"PENDING_PAY".equals(from) && !"CANCELED".equals(from)) return;
        if ("CANCELED".equals(from)) {
            order.setPaidTime(LocalDateTime.now());
            order.setStatus("REFUNDING");
            updateStatus(orderNo, from, order);
            createRefund(order, "AUTO", "超时关闭后到账自动退款");
            saveLog(order, from, "关闭后到账，进入自动退款");
            invalidateDetail(orderNo);
            return;
        }
        order.pay();
        order.setUpdateTime(java.time.LocalDateTime.now());
        updateStatus(orderNo, from, order);
        saveLog(order, from, "支付成功");
        invalidateDetail(orderNo);
        resourceEvent(orderNo, "paid");
        // 通知下游：订单创建/支付完成
        mqSender.send(MqConstants.ORDER_EXCHANGE, MqConstants.ORDER_CREATE_KEY,
                MqMessage.of("order.create", orderNo));
        mqSender.send(MqConstants.NOTIFY_EXCHANGE, "notify.inbox",
                MqMessage.of("order.paid", orderNo + ":" + order.getUserId()));
    }

    /** 师傅接单 */
    @Transactional
    public void accept(String orderNo, Long workerId) {
        var eligibility = userOrderClient.workerEligible(workerId);
        if (eligibility == null || eligibility.getCode() != 200) throw new BizException(ErrorCode.FORBIDDEN);
        Order order = lockOrder(orderNo);
        String from = order.getStatus();
        order.accept(workerId);
        order.setUpdateTime(java.time.LocalDateTime.now());
        com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Order> uw =
            new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<>();
        uw.eq(Order::getOrderId, order.getOrderId()).eq(Order::getOrderNo, orderNo)
          .eq(Order::getStatus, from)
          .set(Order::getStatus, order.getStatus())
          .set(Order::getWorkerId, workerId)
          .set(Order::getAcceptedTime, order.getAcceptedTime())
          .set(Order::getUpdateTime, order.getUpdateTime());
        ensureUpdated(orderMapper.update(null, uw));
        saveLog(order, from, "师傅接单, workerId=" + workerId);
        invalidateDetail(orderNo);
    }

    @Transactional
    public void assign(String orderNo, Long workerId, String reason) {
        if (workerId == null || reason == null || reason.isBlank() || reason.length() > 400) throw new BizException(ErrorCode.PARAM_ERROR);
        if (userOrderClient.workerEligible(workerId).getCode() != 200) throw new BizException(ErrorCode.FORBIDDEN);
        Order order = lockOrder(orderNo);
        String from = order.getStatus();
        if (!List.of("PENDING_ACCEPT", "IN_PROGRESS").contains(from)) throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW);
        int changed = orderMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Order>()
                .eq(Order::getOrderId, order.getOrderId()).eq(Order::getOrderNo, orderNo).eq(Order::getStatus, from)
                .eq(order.getWorkerId() != null, Order::getWorkerId, order.getWorkerId())
                .set(Order::getWorkerId, workerId).set(Order::getStatus, "IN_PROGRESS")
                .set(Order::getAcceptedTime, LocalDateTime.now()).set(Order::getUpdateTime, LocalDateTime.now()));
        ensureUpdated(changed);
        order.setStatus("IN_PROGRESS");
        saveLog(order, from, "人工派单/转派至 " + workerId + "，原因 " + reason);
        invalidateDetail(orderNo);
    }

    @Transactional
    public void decline(String orderNo, Long workerId, String reason) {
        if (reason == null || reason.isBlank() || reason.length() > 400) throw new BizException(ErrorCode.PARAM_ERROR);
        Order order = lockOrder(orderNo);
        if (!workerId.equals(order.getWorkerId()) || !"IN_PROGRESS".equals(order.getStatus())) throw new BizException(ErrorCode.FORBIDDEN);
        ensureUpdated(orderMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Order>()
                .eq(Order::getOrderId, order.getOrderId()).eq(Order::getOrderNo, orderNo).eq(Order::getStatus, "IN_PROGRESS").eq(Order::getWorkerId, workerId)
                .set(Order::getStatus, "PENDING_ACCEPT").set(Order::getWorkerId, null).set(Order::getAcceptedTime, null)));
        order.setStatus("PENDING_ACCEPT");
        saveLog(order, "IN_PROGRESS", "退回工单池，原因 " + reason);
        invalidateDetail(orderNo);
    }

    /** 完成服务 */
    @Transactional
    public void complete(String orderNo, Long workerId) {
        Order order = lockOrder(orderNo);
        if (!workerId.equals(order.getWorkerId())) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }
        String from = order.getStatus();
        order.complete();
        order.setUpdateTime(java.time.LocalDateTime.now());
        updateStatus(orderNo, from, order);
        saveLog(order, from, "服务完成");
        invalidateDetail(orderNo);
    }

    /** 学生验收后才产生结算。旧的 COMPLETED 数据保持可查询。 */
    @Transactional
    public void confirm(String orderNo, Long userId) {
        Order order = lockOrder(orderNo);
        requireOrderOwner(order, userId);
        if ("COMPLETED".equals(order.getStatus())) return;
        if (!"WAIT_CONFIRM".equals(order.getStatus())) throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW);
        order.setStatus("COMPLETED");
        order.setCompleteTime(LocalDateTime.now());
        updateStatus(orderNo, "WAIT_CONFIRM", order);
        saveLog(order, "WAIT_CONFIRM", "学生验收通过");
        invalidateDetail(orderNo);
        Long categoryId = settlementCategory(orderNo);
        String settleData = order.getOrderId() + ":" + orderNo + ":" +
                (order.getWorkerId() != null ? order.getWorkerId() : "0") + ":" +
                order.getActualAmount() + ":" + categoryId;
        mqSender.send(MqConstants.SETTLEMENT_EXCHANGE, MqConstants.SETTLEMENT_SETTLE_KEY,
                MqMessage.of("order.completed", settleData));
        mqSender.send(MqConstants.NOTIFY_EXCHANGE, "notify.inbox",
                MqMessage.of("order.completed", orderNo + ":" + order.getUserId()));
    }

    /** 取消订单 */
    @Transactional
    public void cancel(String orderNo, String reason, Long userId) {
        Order order = lockOrder(orderNo);
        requireOrderOwner(order, userId);
        String from = order.getStatus();
        if (!"PENDING_PAY".equals(from)) throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW);
        order.cancel(reason);
        order.setUpdateTime(java.time.LocalDateTime.now());
        updateStatus(orderNo, from, order);
        resourceEvent(orderNo, "released");
        saveLog(order, from, "取消: " + (reason != null ? reason : "用户取消"));
        invalidateDetail(orderNo);
    }

    /** 申请退款 */
    @Transactional
    public void applyRefund(String orderNo, Long userId) {
        Order order = lockOrder(orderNo);
        requireOrderOwner(order, userId);
        String fromStatus = order.getStatus();
        order.applyRefund();
        order.setUpdateTime(java.time.LocalDateTime.now());
        updateStatus(orderNo, fromStatus, order);
        createRefund(order, "PENDING", "用户申请退款");
        // 记录日志
        saveLog(order, fromStatus, "用户申请退款");
        invalidateDetail(orderNo);
    }

    private void createRefund(Order order, String status, String reason) {
        OrderRefund refund = new OrderRefund();
        refund.setRefundId(idGenerator.nextId());
        refund.setOrderId(order.getOrderId());
        refund.setTenantId(order.getTenantId());
        refund.setOrderNo(order.getOrderNo());
        refund.setUserId(order.getUserId());
        refund.setRefundAmount(order.getActualAmount());
        refund.setReason(reason);
        refund.setStatus(status);
        refund.setApplyTime(LocalDateTime.now());
        refundMapper.insert(refund);
    }

    // ===== 退款审核 =====

    public List<OrderRefund> pendingRefunds() {
        return refundMapper.selectList(
                new LambdaQueryWrapper<OrderRefund>().in(OrderRefund::getStatus, "PENDING", "PROCESSING", "FAILED"));
    }

    @Transactional
    public void approveRefund(Long refundId) {
        OrderRefund refund = refundMapper.selectOne(new LambdaQueryWrapper<OrderRefund>()
                .eq(OrderRefund::getRefundId, refundId).last("FOR UPDATE"));
        if (refund == null) throw new BizException(ErrorCode.NOT_FOUND);
        if ("COMPLETED".equals(refund.getStatus())) return;
        if (!List.of("PENDING", "PROCESSING", "FAILED", "AUTO").contains(refund.getStatus())) {
            throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW);
        }
        refund.setAuditTime(LocalDateTime.now());
        refund.setStatus("PROCESSING");
        try {
            Map<String, Object> result = paymentRefundClient.refund(Map.of("orderNo", refund.getOrderNo(),
                    "amount", refund.getRefundAmount(), "reason", refund.getReason())).getData();
            String status = result == null ? "REFUND_FAILED" : String.valueOf(result.get("status"));
            if ("REFUND_SUCCESS".equals(status)) {
                Order order = lockOrder(refund.getOrderNo());
                if (!"REFUNDING".equals(order.getStatus())) throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW);
                order.setStatus("REFUNDED");
                order.setUpdateTime(LocalDateTime.now());
                updateStatus(order.getOrderNo(), "REFUNDING", order);
                saveLog(order, "REFUNDING", "退款渠道确认成功");
                invalidateDetail(order.getOrderNo());
                resourceEvent(order.getOrderNo(), "released");
                refund.setStatus("COMPLETED");
                refund.setCompleteTime(LocalDateTime.now());
            } else if ("REFUND_FAILED".equals(status)) {
                refund.setStatus("FAILED");
            }
        } catch (feign.FeignException exception) {
            refund.setStatus("FAILED");
        }
        refundMapper.updateById(refund);
    }

    private void resourceEvent(String orderNo, String action) {
        mqSender.send("order.resources.exchange", "", MqMessage.of("order.resource." + action, orderNo));
    }

    @Transactional
    public String expireAndState(String orderNo) {
        Order order = orderMapper.selectOne(new LambdaQueryWrapper<Order>().eq(Order::getOrderNo, orderNo));
        if (order == null) return "MISSING";
        if ("PENDING_PAY".equals(order.getStatus()) && order.getCreateTime().isBefore(LocalDateTime.now().minusMinutes(15))) {
            cancel(orderNo, "超时自动取消", order.getUserId());
            return "CANCELED";
        }
        return order.getStatus();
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
        mqSender.send(MqConstants.IM_EXCHANGE, MqConstants.IM_SYSTEM_KEY,
                MqMessage.of("order.progress", order.getOrderNo() + ":" + order.getUserId() + ":订单进度:"
                        + remark + (fromStatus == null ? "，请在 15 分钟内支付" : "")));
    }

    /** 精准更新状态（避开分片键，避免 ShardingSphere 拒绝） */
    private void updateStatus(String orderNo, String expectedStatus, Order order) {
        com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<Order> uw =
            new com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<>();
        uw.eq(Order::getOrderId, order.getOrderId()).eq(Order::getOrderNo, orderNo)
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
        boolean availableToWorker = "WORKER".equals(userType) && "PENDING_ACCEPT".equals(order.getStatus())
                && order.getWorkerId() == null;
        if (userId == null || (!userId.equals(order.getUserId())
                && !userId.equals(order.getWorkerId())
                && !availableToWorker
                && !"ADMIN".equals(userType))) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }
        OrderSnapshot snapshot = getSnapshot(orderNo);
        Map<String, Object> result = new HashMap<>();
        result.put("order", order);
        var studentContact = userOrderClient.contact(order.getUserId());
        result.put("studentContact", studentContact == null ? null : studentContact.getData());
        if (order.getWorkerId() != null) {
            var workerContact = userOrderClient.contact(order.getWorkerId());
            result.put("workerContact", workerContact == null ? null : workerContact.getData());
        }
        result.put("snapshot", snapshot != null ? JSONUtil.parseObj(snapshot.getSnapshotData()) : null);
        result.put("logs", logMapper.selectList(new LambdaQueryWrapper<OrderLog>()
                .eq(OrderLog::getOrderNo, orderNo).orderByAsc(OrderLog::getCreateTime)));
        return result;
    }

    public Map<String, Object> paymentInfo(String orderNo, Long userId) {
        Order order = getByOrderNo(orderNo);
        requireOrderOwner(order, userId);
        if (!"PENDING_PAY".equals(order.getStatus()) && order.getPaidTime() == null) {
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

    public List<Order> workOrders(boolean pool, String status, int page, int size, Long workerId) {
        validatePage(page, size);
        var query = new LambdaQueryWrapper<Order>();
        if (pool) query.eq(Order::getStatus, "PENDING_ACCEPT")
                .and(wrapper -> wrapper.isNull(Order::getWorkerId).or().eq(Order::getWorkerId, workerId));
        else query.eq(Order::getWorkerId, workerId).eq(status != null && !status.isBlank(), Order::getStatus, status);
        List<Order> orders = orderMapper.selectPage(new Page<Order>(page, size), query.orderByDesc(Order::getCreateTime, Order::getOrderId)).getRecords();
        if (orders.isEmpty()) return orders;
        var snapshots = snapshotMapper.selectList(new LambdaQueryWrapper<OrderSnapshot>()
                .in(OrderSnapshot::getOrderNo, orders.stream().map(Order::getOrderNo).toList()));
        var byOrder = snapshots.stream().collect(java.util.stream.Collectors.toMap(OrderSnapshot::getOrderNo,
                row -> JSONUtil.parseObj(row.getSnapshotData()), (first, second) -> first));
        for (Order order : orders) {
            var snapshot = byOrder.get(order.getOrderNo());
            if (snapshot == null) continue;
            var service = snapshot.getJSONObject("service");
            var sku = snapshot.getJSONObject("sku");
            var address = snapshot.getJSONObject("address");
            order.setServiceName(service == null ? null : service.getStr("name"));
            order.setSkuName(sku == null ? null : sku.getStr("name"));
            order.setServiceRequest(snapshot.getStr("serviceRequest"));
            if (address != null) order.setAddressText(java.util.stream.Stream.of("campusName", "buildingName", "roomNumber")
                    .map(address::getStr).filter(value -> value != null && !value.isBlank())
                    .collect(java.util.stream.Collectors.joining(" ")));
        }
        return orders;
    }

    public List<Order> adminOrders(String status, int page, int size) {
        validatePage(page, size);
        return orderMapper.selectPage(new Page<Order>(page, size), new LambdaQueryWrapper<Order>()
                .eq(status != null && !status.isBlank(), Order::getStatus, status).orderByDesc(Order::getCreateTime)).getRecords();
    }

    public Order reviewInfo(Long orderId, Long userId) {
        Order order = orderMapper.selectOne(new LambdaQueryWrapper<Order>().eq(Order::getOrderId, orderId));
        if (order == null) {
            // Service orders and maintenance requests share the same global ID generator.
            var request = maintenanceRequests.selectById(orderId);
            if (request == null) throw new BizException(ErrorCode.ORDER_NOT_FOUND);
            order = new Order();
            order.setOrderId(request.getId());
            order.setOrderNo(request.getRequestNo());
            order.setTenantId(request.getTenantId());
            order.setUserId(request.getUserId());
            order.setWorkerId(request.getWorkerId());
            order.setStatus(request.getStatus());
        }
        requireOrderOwner(order, userId);
        return order;
    }

    private Order lockOrder(String orderNo) {
        Order located = getByOrderNo(orderNo);
        Order locked = orderMapper.selectOne(new LambdaQueryWrapper<Order>()
                .eq(Order::getOrderId, located.getOrderId()).eq(Order::getOrderNo, orderNo).last("FOR UPDATE"));
        if (locked == null) throw new BizException(ErrorCode.ORDER_NOT_FOUND);
        return locked;
    }

    private void validatePage(int page, int size) {
        if (page < 1 || size < 1 || size > 100) throw new BizException(ErrorCode.PARAM_ERROR);
    }

    // ===== 内部方法 =====

    Order getByOrderNo(String orderNo) {
        Order order = orderMapper.selectOne(
                new LambdaQueryWrapper<Order>().eq(Order::getOrderNo, orderNo));
        if (order == null) throw new BizException(ErrorCode.ORDER_NOT_FOUND);
        return order;
    }

    private void saveSnapshot(Order order, Map<String, Object> productData, Map<?, ?> skuData, Map<String, Object> addressData) {
        OrderSnapshot snapshot = new OrderSnapshot();
        snapshot.setSnapshotId(idGenerator.nextId());
        snapshot.setOrderId(order.getOrderId());
        snapshot.setTenantId(order.getTenantId());
        snapshot.setOrderNo(order.getOrderNo());
        snapshot.setCreateTime(java.time.LocalDateTime.now());
        Map<String, Object> data = new HashMap<>();
        data.put("service", productData.get("spu"));
        data.put("sku", skuData);
        data.put("address", addressData);
        data.put("serviceRequest", order.getServiceRequest());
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

    private void invalidateDetail(String orderNo) {
        try { redisTemplate.delete("order:detail:" + orderNo); }
        catch (RuntimeException failure) { log.warn("订单缓存失效失败 {}", orderNo, failure); }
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
        return Map.of("todayOrders", count, "todayGMV", gmv == null ? BigDecimal.ZERO : gmv);
    }

    public long todayOrderCount(long tenantId) {
        java.time.LocalDate today = java.time.LocalDate.now();
        return orderMapper.todayOrderCountForTenant(tenantId, today.atStartOfDay(), today.plusDays(1).atStartOfDay());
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
