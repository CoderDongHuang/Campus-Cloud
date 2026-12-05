package com.sharecampus.payment.service;

import cn.hutool.core.util.IdUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.sharecampus.common.core.exception.BizException;
import com.sharecampus.common.core.exception.ErrorCode;
import com.sharecampus.common.mq.MqConstants;
import com.sharecampus.common.mq.MqMessage;
import com.sharecampus.common.mq.MqSender;
import com.sharecampus.common.security.UserContext;
import com.sharecampus.payment.channel.PaymentChannel;
import com.sharecampus.payment.entity.PayOrder;
import com.sharecampus.payment.entity.PayRefund;
import com.sharecampus.payment.mapper.PayOrderMapper;
import com.sharecampus.payment.mapper.PayRefundMapper;
import com.sharecampus.payment.feign.OrderPaymentClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentService {

    private final PayOrderMapper payOrderMapper;
    private final PaymentChannel paymentChannel;
    private final MqSender mqSender;
    private final StringRedisTemplate redisTemplate;
    private final OrderPaymentClient orderPaymentClient;
    private final PayRefundMapper payRefundMapper;

    /** 发起支付 */
    @Transactional
    public PayOrder pay(Long orderId, String orderNo, BigDecimal amount, Long userId) {
        Map<String, Object> order = orderPaymentClient.paymentInfo(orderNo,
                "campus-cloud-gateway-2026", String.valueOf(userId),
                String.valueOf(UserContext.currentTenantId()),
                UserContext.get() != null ? UserContext.get().getUserType() : "").getData();
        if (order == null || !orderId.equals(((Number) order.get("orderId")).longValue())
                || new BigDecimal(order.get("amount").toString()).compareTo(amount) != 0
                || !userId.equals(((Number) order.get("userId")).longValue())) {
            throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW);
        }
        String payOrderNo = "PAY" + IdUtil.getSnowflake().nextIdStr();
        PayOrder payOrder = new PayOrder();
        payOrder.setPayOrderNo(payOrderNo);
        payOrder.setOrderId(orderId);
        payOrder.setOrderNo(orderNo);
        payOrder.setUserId(userId);
        payOrder.setAmount(amount);
        payOrder.setChannel(paymentChannel.channelName());
        payOrder.setStatus("WAIT_PAY");
        payOrder.setExpireTime(LocalDateTime.now().plusMinutes(15));
        payOrderMapper.insert(payOrder);

        // 调用支付渠道
        String tradeNo = paymentChannel.pay(payOrderNo, amount, "校享云订单-" + orderNo);
        payOrder.setChannelTradeNo(tradeNo);
        payOrder.setStatus("PAYING");
        payOrderMapper.updateById(payOrder);
        return payOrder;
    }

    /** 支付回调（幂等） */
    @Transactional
    public void handleCallback(String channelTradeNo, Map<String, String> params) {
        String lockKey = "pay:callback:" + channelTradeNo;
        Boolean locked = redisTemplate.opsForValue()
                .setIfAbsent(lockKey, "1", Duration.ofSeconds(10));
        if (Boolean.FALSE.equals(locked)) return;

        try {
            PayOrder existing = payOrderMapper.selectOne(
                    new LambdaQueryWrapper<PayOrder>().eq(PayOrder::getChannelTradeNo, channelTradeNo));
            // 幂等：已支付直接返回
            if (existing != null && "PAY_SUCCESS".equals(existing.getStatus())) return;
            // 支付单不存在（事务未提交或回调过早），抛异常等MQ重试
            if (existing == null) {
                log.warn("支付单不存在，等待重试: channelTradeNo={}", channelTradeNo);
                throw new BizException(ErrorCode.PAY_ORDER_NOT_FOUND);
            }
            if (!paymentChannel.verifyCallback(params)) {
                throw new BizException(ErrorCode.PAY_CALLBACK_ERROR);
            }
            existing.setStatus("PAY_SUCCESS");
            existing.setPayTime(LocalDateTime.now());
            existing.setCallbackData(params.toString());
            payOrderMapper.updateById(existing);
            mqSender.send(MqConstants.PAYMENT_EXCHANGE, "payment.callback.success",
                    MqMessage.of("pay.success", existing.getOrderNo()));
        } finally {
            redisTemplate.delete(lockKey);
        }
    }

    /** 退款 */
    @Transactional
    public PayRefund refund(String orderNo, BigDecimal amount, String reason) {
        PayOrder payOrder = payOrderMapper.selectOne(
                new LambdaQueryWrapper<PayOrder>().eq(PayOrder::getOrderNo, orderNo));
        if (payOrder == null || !"PAY_SUCCESS".equals(payOrder.getStatus())) {
            throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW);
        }
        if (amount.compareTo(payOrder.getAmount()) > 0) {
            throw new BizException(ErrorCode.REFUND_AMOUNT_EXCEED);
        }
        if (amount.signum() <= 0) {
            throw new BizException(ErrorCode.REFUND_AMOUNT_EXCEED);
        }
        Long activeRefunds = payRefundMapper.selectCount(new LambdaQueryWrapper<PayRefund>()
                .eq(PayRefund::getPayOrderNo, payOrder.getPayOrderNo())
                .in(PayRefund::getStatus, "REFUNDING", "REFUND_SUCCESS"));
        if (activeRefunds != null && activeRefunds > 0) {
            throw new BizException(ErrorCode.ORDER_STATUS_NOT_ALLOW);
        }
        PayRefund refund = new PayRefund();
        refund.setRefundNo("RFD" + IdUtil.getSnowflake().nextIdStr());
        refund.setPayOrderNo(payOrder.getPayOrderNo());
        refund.setOrderNo(orderNo);
        refund.setRefundAmount(amount);
        refund.setReason(reason);
        refund.setStatus("REFUNDING");
        String channelRefundNo = paymentChannel.refund(
                payOrder.getChannelTradeNo(), amount, payOrder.getAmount(), reason);
        refund.setChannelRefundNo(channelRefundNo);
        refund.setStatus("REFUND_SUCCESS");
        payRefundMapper.insert(refund);
        return refund;
    }
}
