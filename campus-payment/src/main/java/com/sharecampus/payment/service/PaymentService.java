package com.sharecampus.payment.service;

import cn.hutool.core.util.IdUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.sharecampus.common.core.exception.BizException;
import com.sharecampus.common.core.exception.ErrorCode;
import com.sharecampus.common.mq.MqConstants;
import com.sharecampus.common.mq.MqMessage;
import com.sharecampus.common.mq.MqSender;
import com.sharecampus.common.security.AccessGuard;
import com.sharecampus.common.security.UserContext;
import com.sharecampus.payment.channel.PaymentChannel;
import com.sharecampus.payment.entity.PayOrder;
import com.sharecampus.payment.entity.PayRefund;
import com.sharecampus.payment.mapper.PayOrderMapper;
import com.sharecampus.payment.mapper.PayRefundMapper;
import com.sharecampus.payment.feign.OrderPaymentClient;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.List;

@Service
@RequiredArgsConstructor
public class PaymentService {
    private final PayOrderMapper payOrderMapper;
    private final PaymentChannel paymentChannel;
    private final MqSender mqSender;
    private final StringRedisTemplate redisTemplate;
    private final OrderPaymentClient orderPaymentClient;
    private final PayRefundMapper payRefundMapper;

    @Transactional
    public PayOrder tip(Long orderId, BigDecimal amount, String requestId) {
        AccessGuard.requireRole("STUDENT");
        if (orderId == null || amount == null || amount.signum() <= 0
                || amount.compareTo(new BigDecimal("99999999.99")) > 0
                || amount.stripTrailingZeros().scale() > 2 || requestId == null
                || !requestId.matches("[a-zA-Z0-9-]{16,64}")) throw new BizException(ErrorCode.PARAM_ERROR);
        var response = orderPaymentClient.reviewInfo(orderId, "campus-cloud-gateway-2026",
                AccessGuard.userId().toString(), String.valueOf(AccessGuard.tenantId()), "STUDENT");
        var order = response == null ? null : response.getData();
        if (response == null || response.getCode() != 200 || order == null
                || !"COMPLETED".equals(order.get("status")) || order.get("workerId") == null
                || !orderId.toString().equals(String.valueOf(order.get("orderId")))
                || !AccessGuard.userId().toString().equals(String.valueOf(order.get("userId"))))
            throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW, "请在本人订单验收完成后打赏");
        String orderNo = order.get("orderNo").toString();
        String guardKey = "TIPUSER" + AccessGuard.userId();
        payOrderMapper.ensureGuard(AccessGuard.tenantId(), guardKey);
        payOrderMapper.lockGuard(AccessGuard.tenantId(), guardKey);
        PayOrder existing = payOrderMapper.selectOne(new LambdaQueryWrapper<PayOrder>()
                .eq(PayOrder::getUserId, AccessGuard.userId()).eq(PayOrder::getRequestId, requestId));
        if (existing != null) {
            if (!orderId.equals(existing.getOrderId()) || amount.compareTo(existing.getAmount()) != 0)
                throw new BizException(ErrorCode.PARAM_ERROR, "重复请求的打赏内容不一致");
            return existing;
        }
        PayOrder payment = new PayOrder();
        String digest = cn.hutool.crypto.digest.DigestUtil.sha256Hex(
                AccessGuard.tenantId() + ":" + AccessGuard.userId() + ":" + requestId);
        String id = new java.math.BigInteger(digest.substring(0, 24), 16).toString();
        payment.setPayOrderNo("PAY" + id);
        payment.setOrderNo("TIP" + id);
        payment.setOrderId(orderId);
        payment.setRelatedOrderNo(orderNo);
        payment.setWorkerId(Long.valueOf(order.get("workerId").toString()));
        payment.setUserId(AccessGuard.userId());
        payment.setBusinessType("TIP");
        payment.setRequestId(requestId);
        payment.setAmount(amount);
        payment.setChannel(paymentChannel.channelName());
        payment.setStatus("PAYING");
        payment.setExpireTime(LocalDateTime.now().plusMinutes(15));
        payOrderMapper.insert(payment);
        payment.setChannelTradeNo(paymentChannel.pay(payment.getPayOrderNo(), amount, "服务打赏-" + orderNo));
        payOrderMapper.updateById(payment);
        if ("mock".equals(paymentChannel.channelName())) markPaid(payment, "测试渠道确认成功");
        return payment;
    }

    public List<PayOrder> tips(Long orderId) {
        AccessGuard.requireRole("STUDENT");
        return payOrderMapper.selectList(new LambdaQueryWrapper<PayOrder>()
                .eq(PayOrder::getOrderId, orderId).eq(PayOrder::getUserId, AccessGuard.userId())
                .eq(PayOrder::getBusinessType, "TIP").orderByDesc(PayOrder::getCreateTime));
    }

    public List<PayOrder> receivedTips() {
        AccessGuard.requireRole("WORKER");
        return payOrderMapper.selectList(new LambdaQueryWrapper<PayOrder>()
                .eq(PayOrder::getWorkerId, AccessGuard.userId()).eq(PayOrder::getBusinessType, "TIP")
                .eq(PayOrder::getStatus, "PAY_SUCCESS").orderByDesc(PayOrder::getPayTime));
    }

    public Map<String, Object> receivedTipsSummary() {
        AccessGuard.requireRole("WORKER");
        QueryWrapper<PayOrder> totalQuery = new QueryWrapper<PayOrder>()
                .select("COALESCE(SUM(amount), 0)")
                .eq("worker_id", AccessGuard.userId()).eq("business_type", "TIP").eq("status", "PAY_SUCCESS");
        Object total = payOrderMapper.selectObjs(totalQuery).stream().findFirst().orElse(BigDecimal.ZERO);
        return Map.of("totalAmount", total);
    }

    public List<PayOrder> adminTips() {
        AccessGuard.requireRole("ADMIN");
        return payOrderMapper.selectList(new LambdaQueryWrapper<PayOrder>()
                .eq(PayOrder::getBusinessType, "TIP").orderByDesc(PayOrder::getCreateTime));
    }

    @Transactional
    public PayOrder pay(Long orderId, String orderNo, BigDecimal amount, Long userId) {
        if (amount == null || amount.signum() < 0 || amount.stripTrailingZeros().scale() > 2) throw new BizException(ErrorCode.PARAM_ERROR);
        if (userId == null || orderId == null || orderNo == null) throw new BizException(ErrorCode.PARAM_ERROR);
        Map<String, Object> order = orderPaymentClient.paymentInfo(orderNo,
                "campus-cloud-gateway-2026", String.valueOf(userId), String.valueOf(AccessGuard.tenantId()),
                UserContext.get() != null ? UserContext.get().getUserType() : "").getData();
        if (order == null || !orderId.toString().equals(String.valueOf(order.get("orderId")))
                || new BigDecimal(order.get("amount").toString()).compareTo(amount) != 0
                || !userId.toString().equals(String.valueOf(order.get("userId")))) {
            throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW);
        }
        payOrderMapper.ensureGuard(AccessGuard.tenantId(), orderNo);
        payOrderMapper.lockGuard(AccessGuard.tenantId(), orderNo);
        PayOrder existing = payOrderMapper.selectOne(new LambdaQueryWrapper<PayOrder>()
                .eq(PayOrder::getOrderNo, orderNo).orderByDesc(PayOrder::getPayTime).orderByDesc(PayOrder::getCreateTime).last("LIMIT 1 FOR UPDATE"));
        if (existing != null) {
            if (!userId.equals(existing.getUserId())) throw new BizException(ErrorCode.FORBIDDEN);
            return existing;
        }
        PayOrder payOrder = new PayOrder();
        payOrder.setPayOrderNo("campus".equals(paymentChannel.channelName())
                ? "PAY" + AccessGuard.tenantId() + "-" + orderId : "PAY" + IdUtil.getSnowflake().nextIdStr());
        payOrder.setOrderId(orderId);
        payOrder.setOrderNo(orderNo);
        payOrder.setUserId(userId);
        payOrder.setAmount(amount);
        payOrder.setChannel(paymentChannel.channelName());
        payOrder.setStatus("PAYING");
        payOrder.setExpireTime(LocalDateTime.now().plusMinutes(15));
        payOrderMapper.insert(payOrder);
        payOrder.setChannelTradeNo(paymentChannel.pay(payOrder.getPayOrderNo(), amount, "校享云订单-" + orderNo));
        payOrderMapper.updateById(payOrder);
        // Mock follows the same persisted success and event delivery path as a verified payment.
        if ("mock".equals(paymentChannel.channelName())) markPaid(payOrder, "模拟渠道确认成功");
        return payOrder;
    }

    @Transactional
    public void handleCallback(String channelTradeNo, Map<String, String> params) {
        // Mock success is only generated by pay(), never by caller-supplied callbacks.
        if ("mock".equals(paymentChannel.channelName()) || !paymentChannel.verifyCallback(params)) {
            throw new BizException(ErrorCode.PAY_CALLBACK_ERROR);
        }
        PayOrder existing = payOrderMapper.selectOne(new LambdaQueryWrapper<PayOrder>()
                .eq(PayOrder::getChannelTradeNo, channelTradeNo).last("FOR UPDATE"));
        if (existing == null) throw new BizException(ErrorCode.PAY_ORDER_NOT_FOUND);
        if (!paymentChannel.channelName().equals(existing.getChannel())
                || params.get("amount") == null || existing.getAmount().compareTo(new BigDecimal(params.get("amount"))) != 0
                || !existing.getPayOrderNo().equals(params.get("payOrderNo"))
                || !"SUCCESS".equals(params.get("status"))) throw new BizException(ErrorCode.PAY_CALLBACK_ERROR);
        markPaid(existing, params.toString());
    }

    @Transactional
    public void handleCampusCallback(String body, String timestamp, String nonce, String signature) {
        if (!"campus".equals(paymentChannel.channelName())) throw new BizException(ErrorCode.PAY_CALLBACK_ERROR);
        Map<String, String> params = paymentChannel.parseCallback(body, timestamp, nonce, signature);
        UserContext previous = UserContext.get();
        UserContext identity = new UserContext();
        identity.setTenantId(Long.valueOf(params.get("tenantId")));
        try {
            UserContext.set(identity);
            handleCallback(params.get("tradeNo"), params);
        } finally {
            if (previous == null) UserContext.clear();
            else UserContext.set(previous);
        }
    }

    public Map<String, String> launch(String orderNo) {
        PayOrder payment = query(orderNo, AccessGuard.userId());
        if (!"PAYING".equals(payment.getStatus())) return Map.of();
        if (!paymentChannel.channelName().equals(payment.getChannel())) throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW);
        return paymentChannel.launch(payment.getChannelTradeNo());
    }

    private void markPaid(PayOrder payment, String evidence) {
        if ("PAY_SUCCESS".equals(payment.getStatus())) return;
        if (!"PAYING".equals(payment.getStatus())) throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW);
        payment.setStatus("PAY_SUCCESS");
        payment.setPayTime(LocalDateTime.now());
        payment.setCallbackData(evidence);
        payOrderMapper.updateById(payment);
        if ("TIP".equals(payment.getBusinessType())) {
            mqSender.send(MqConstants.SETTLEMENT_EXCHANGE, MqConstants.SETTLEMENT_TIP_KEY,
                    MqMessage.of("tip.paid", payment.getPayOrderNo() + ":" + payment.getWorkerId() + ":" + payment.getAmount()));
        } else {
            mqSender.send(MqConstants.PAYMENT_EXCHANGE, "payment.callback.success",
                    MqMessage.of("pay.success", payment.getOrderNo()));
        }
    }

    @Transactional
    public PayRefund refund(String orderNo, BigDecimal amount, String reason) {
        if (amount == null || amount.signum() < 0 || amount.stripTrailingZeros().scale() > 2) {
            throw new BizException(ErrorCode.PARAM_ERROR);
        }
        PayOrder payment = payOrderMapper.selectOne(new LambdaQueryWrapper<PayOrder>()
                .eq(PayOrder::getOrderNo, orderNo).orderByDesc(PayOrder::getPayTime).orderByDesc(PayOrder::getCreateTime).last("LIMIT 1 FOR UPDATE"));
        if (payment == null || !"PAY_SUCCESS".equals(payment.getStatus())) {
            throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW);
        }
        if (!paymentChannel.channelName().equals(payment.getChannel())) {
            throw new BizException(ErrorCode.PARAM_ERROR.getCode(), "退款需要使用原支付渠道");
        }
        if (amount.compareTo(payment.getAmount()) > 0) throw new BizException(ErrorCode.REFUND_AMOUNT_EXCEED);
        if (amount.signum() == 0 && payment.getAmount().signum() > 0) throw new BizException(ErrorCode.PARAM_ERROR);
        PayRefund refund = payRefundMapper.selectOne(new LambdaQueryWrapper<PayRefund>()
                .eq(PayRefund::getPayOrderNo, payment.getPayOrderNo()).orderByDesc(PayRefund::getCreateTime).last("LIMIT 1"));
        if (refund != null) {
            if (amount.compareTo(refund.getRefundAmount()) != 0) throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW);
            if ("REFUND_SUCCESS".equals(refund.getStatus())) return refund;
        } else {
            refund = new PayRefund();
            refund.setRefundNo("RFD" + IdUtil.getSnowflake().nextIdStr());
            refund.setPayOrderNo(payment.getPayOrderNo());
            refund.setOrderNo(orderNo);
            refund.setRefundAmount(amount);
            refund.setReason(reason);
            refund.setStatus("REFUNDING");
            payRefundMapper.insert(refund);
        }
        if (amount.signum() == 0) {
            refund.setStatus("REFUND_SUCCESS");
            refund.setRefundTime(LocalDateTime.now());
            payRefundMapper.updateById(refund);
            return refund;
        }
        try {
            String channelRefundNo = paymentChannel.refundWithId(refund.getRefundNo(),
                    payment.getChannelTradeNo(), amount, payment.getAmount(), reason);
            refund.setChannelRefundNo(channelRefundNo);
            refund.setStatus("SUCCESS".equals(paymentChannel.queryRefund(channelRefundNo)) ? "REFUND_SUCCESS" : "REFUNDING");
        } catch (RuntimeException exception) {
            refund.setStatus("REFUND_FAILED");
        }
        if ("REFUND_SUCCESS".equals(refund.getStatus())) refund.setRefundTime(LocalDateTime.now());
        payRefundMapper.updateById(refund);
        return refund;
    }

    public PayOrder query(String orderNo, Long userId) {
        PayOrder payment = payOrderMapper.selectOne(new LambdaQueryWrapper<PayOrder>().eq(PayOrder::getOrderNo, orderNo).orderByDesc(PayOrder::getCreateTime).last("LIMIT 1"));
        if (payment == null) throw new BizException(ErrorCode.PAY_ORDER_NOT_FOUND);
        if (!userId.equals(payment.getUserId())) throw new BizException(ErrorCode.FORBIDDEN);
        return payment;
    }

    public Map<String, Object> reconciliationEvidence(String orderNo) {
        PayOrder payment = payOrderMapper.selectOne(new LambdaQueryWrapper<PayOrder>()
                .eq(PayOrder::getOrderNo, orderNo).orderByDesc(PayOrder::getPayTime)
                .orderByDesc(PayOrder::getCreateTime).last("LIMIT 1"));
        if (payment == null) throw new BizException(ErrorCode.PAY_ORDER_NOT_FOUND);
        if (!paymentChannel.channelName().equals(payment.getChannel())) {
            throw new BizException(ErrorCode.PARAM_ERROR.getCode(), "对账需要使用原支付渠道");
        }
        return Map.of("status", payment.getStatus(), "amount", payment.getAmount(),
                "channelStatus", paymentChannel.query(payment.getChannelTradeNo()));
    }

}
