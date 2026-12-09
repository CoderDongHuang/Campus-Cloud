package com.sharecampus.order.service;
import com.sharecampus.order.mapper.OrderRefundMapper;
import com.sharecampus.common.mq.MqMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.scheduling.annotation.Scheduled;
@Component
@Slf4j
@RequiredArgsConstructor
public class RefundRetryJob {
    private final OrderRefundMapper refundMapper;
    private final OrderService orderService;
    @Scheduled(fixedDelayString = "${campus.refund.retry-delay-ms:60000}")
    public void retry() {
        for (var refund : refundMapper.retryableAllTenants()) {
            MqMessage context = MqMessage.of("refund.retry", refund.getOrderNo());
            context.setTenantId(refund.getTenantId());
            try { context.withTenant(() -> orderService.approveRefund(refund.getRefundId())); }
            catch (RuntimeException failure) { log.warn("退款补偿失败 {}", refund.getOrderNo(), failure); }
        }
    }
}
