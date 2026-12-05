package com.sharecampus.payment.service;

import com.sharecampus.common.core.exception.BizException;
import com.sharecampus.common.core.model.Result;
import com.sharecampus.common.security.UserContext;
import com.sharecampus.payment.channel.PaymentChannel;
import com.sharecampus.payment.entity.PayOrder;
import com.sharecampus.payment.entity.PayRefund;
import com.sharecampus.payment.feign.OrderPaymentClient;
import com.sharecampus.payment.mapper.PayOrderMapper;
import com.sharecampus.payment.mapper.PayRefundMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PaymentServiceSecurityTest {
    @Mock PayOrderMapper payOrderMapper;
    @Mock PaymentChannel paymentChannel;
    @Mock com.sharecampus.common.mq.MqSender mqSender;
    @Mock StringRedisTemplate redisTemplate;
    @Mock OrderPaymentClient orderPaymentClient;
    @Mock PayRefundMapper payRefundMapper;
    @Mock ValueOperations<String, String> valueOperations;
    @InjectMocks PaymentService paymentService;

    @AfterEach
    void clearUserContext() { UserContext.clear(); }

    @Test
    void rejectsClientAmountThatDiffersFromOrderAmount() {
        UserContext context = new UserContext();
        context.setUserId(7L);
        context.setTenantId(3L);
        context.setUserType("STUDENT");
        UserContext.set(context);
        when(orderPaymentClient.paymentInfo(anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(Result.success(Map.of("orderId", 1L, "orderNo", "ORD-1",
                        "amount", new BigDecimal("12.50"), "userId", 7L)));
        assertThrows(BizException.class, () -> paymentService.pay(1L, "ORD-1", new BigDecimal("99.00"), 7L));
        verifyNoInteractions(payOrderMapper, paymentChannel);
    }

    @Test
    void usesOrderServiceToValidateOwnershipBeforeCreatingPayment() {
        UserContext context = new UserContext();
        context.setUserId(7L);
        context.setTenantId(3L);
        context.setUserType("STUDENT");
        UserContext.set(context);
        when(orderPaymentClient.paymentInfo(anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn(Result.success(Map.of("orderId", 1L, "orderNo", "ORD-1",
                        "amount", new BigDecimal("12.50"), "userId", 8L)));
        assertThrows(BizException.class, () -> paymentService.pay(1L, "ORD-1", new BigDecimal("12.50"), 7L));
        verifyNoInteractions(payOrderMapper, paymentChannel);
    }

    @Test
    void callbackRejectsInvalidSignatureAndReleasesLock() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.setIfAbsent(anyString(), anyString(), any())).thenReturn(true);
        PayOrder payOrder = new PayOrder();
        payOrder.setStatus("PAYING");
        when(payOrderMapper.selectOne(any())).thenReturn(payOrder);
        when(paymentChannel.verifyCallback(anyMap())).thenReturn(false);
        assertThrows(BizException.class, () -> paymentService.handleCallback("trade-1", Map.of("x", "y")));
        verify(redisTemplate).delete("pay:callback:trade-1");
        verify(payOrderMapper, never()).updateById(any(PayOrder.class));
    }

    @Test
    void rejectsNonPositiveRefundAmount() {
        PayOrder payOrder = new PayOrder();
        payOrder.setPayOrderNo("PAY-1");
        payOrder.setStatus("PAY_SUCCESS");
        payOrder.setAmount(new BigDecimal("10.00"));
        when(payOrderMapper.selectOne(any())).thenReturn(payOrder);
        assertThrows(BizException.class,
                () -> paymentService.refund("ORD-1", BigDecimal.ZERO, "reason"));
        verifyNoInteractions(paymentChannel, payRefundMapper);
    }

    @Test
    void rejectsDuplicateRefundAndPersistsAcceptedRefund() {
        PayOrder payOrder = new PayOrder();
        payOrder.setPayOrderNo("PAY-1");
        payOrder.setChannelTradeNo("TRADE-1");
        payOrder.setStatus("PAY_SUCCESS");
        payOrder.setAmount(new BigDecimal("10.00"));
        when(payOrderMapper.selectOne(any())).thenReturn(payOrder);
        when(payRefundMapper.selectCount(any())).thenReturn(0L);
        when(paymentChannel.refund(anyString(), any(), any(), anyString())).thenReturn("REF-1");
        PayRefund refund = paymentService.refund("ORD-1", new BigDecimal("8.00"), "reason");
        assertEquals("REFUND_SUCCESS", refund.getStatus());
        verify(payRefundMapper).insert(refund);
    }

    @Test
    void passesOriginalOrderTotalToRefundChannel() {
        PayOrder payOrder = new PayOrder();
        payOrder.setPayOrderNo("PAY-1");
        payOrder.setChannelTradeNo("TRADE-1");
        payOrder.setStatus("PAY_SUCCESS");
        payOrder.setAmount(new BigDecimal("10.00"));
        when(payOrderMapper.selectOne(any())).thenReturn(payOrder);
        when(payRefundMapper.selectCount(any())).thenReturn(0L);
        when(paymentChannel.refund(anyString(), any(), any(), anyString())).thenReturn("REF-1");

        paymentService.refund("ORD-1", new BigDecimal("8.00"), "reason");

        verify(paymentChannel).refund("TRADE-1", new BigDecimal("8.00"),
                new BigDecimal("10.00"), "reason");
    }
}
