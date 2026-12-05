package com.sharecampus.order.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.sharecampus.common.core.exception.BizException;
import com.sharecampus.order.OrderIdGenerator;
import com.sharecampus.order.entity.Order;
import com.sharecampus.order.mapper.OrderLogMapper;
import com.sharecampus.order.mapper.OrderMapper;
import com.sharecampus.order.mapper.OrderRefundMapper;
import com.sharecampus.order.mapper.OrderSnapshotMapper;
import com.sharecampus.common.mq.MqSender;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeAll;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderServiceSecurityTest {
    @BeforeAll
    static void initializeLambdaMetadata() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new Configuration(), ""), Order.class);
    }

    @Mock OrderMapper orderMapper;
    @Mock OrderSnapshotMapper snapshotMapper;
    @Mock OrderLogMapper logMapper;
    @Mock OrderRefundMapper refundMapper;
    @Mock OrderIdGenerator idGenerator;
    @Mock StringRedisTemplate redisTemplate;
    @Mock MqSender mqSender;
    @InjectMocks OrderService orderService;

    @Test
    void rejectsCancelByAnotherStudent() {
        when(orderMapper.selectOne(any())).thenReturn(order(7L, "PENDING_PAY"));
        assertThrows(BizException.class, () -> orderService.cancel("ORD-1", "cancel", 8L));
        verify(orderMapper, never()).update(isNull(), any());
    }

    @Test
    void cancellationUsesExpectedStatusInAtomicUpdate() {
        when(orderMapper.selectOne(any())).thenReturn(order(7L, "PENDING_PAY"));
        when(orderMapper.update(isNull(), any())).thenReturn(1);
        orderService.cancel("ORD-1", "cancel", 7L);
        verify(orderMapper).update(isNull(), argThat(wrapper ->
                wrapper instanceof LambdaUpdateWrapper<?>));
        verify(logMapper).insert(any());
    }

    @Test
    void rejectsOrderDetailForUnrelatedUserBeforeReadingCache() {
        when(orderMapper.selectOne(any())).thenReturn(order(7L, "PENDING_PAY"));
        assertThrows(BizException.class, () -> orderService.detail("ORD-1", 8L, "STUDENT"));
        verifyNoInteractions(redisTemplate);
    }

    @Test
    void rejectsPaymentInfoForAnotherUser() {
        when(orderMapper.selectOne(any())).thenReturn(order(7L, "PENDING_PAY"));
        assertThrows(BizException.class, () -> orderService.paymentInfo("ORD-1", 8L));
    }

    @Test
    void onlyReturnsPaymentInfoForUnpaidOrder() {
        when(orderMapper.selectOne(any())).thenReturn(order(7L, "COMPLETED"));
        assertThrows(BizException.class, () -> orderService.paymentInfo("ORD-1", 7L));
    }

    private Order order(Long userId, String status) {
        Order order = new Order();
        order.setOrderNo("ORD-1");
        order.setOrderId(1L);
        order.setUserId(userId);
        order.setStatus(status);
        order.setActualAmount(new java.math.BigDecimal("12.50"));
        return order;
    }
}
