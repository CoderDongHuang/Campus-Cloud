package com.sharecampus.coupon.service;
import com.sharecampus.coupon.mapper.UserCouponMapper;
import com.sharecampus.coupon.feign.ReservationOrderClient;
import com.sharecampus.common.mq.MqMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.scheduling.annotation.*;
@Component
@EnableScheduling
@Slf4j
@RequiredArgsConstructor
public class ReservationReconciler {
    private final UserCouponMapper mapper;
    private final ReservationOrderClient orderClient;
    private final CouponService couponService;
    @Scheduled(fixedDelayString = "${campus.reservation.retry-delay-ms:60000}")
    public void reconcile() {
        for (var row : mapper.staleHolds()) {
            MqMessage context = MqMessage.of("reservation.reconcile", row.getUsedOrderNo());
            context.setTenantId(row.getTenantId());
            context.withTenant(() -> {
                try {
                    var response = orderClient.state(row.getUsedOrderNo());
                    if (response.getCode() == 200 && java.util.List.of("MISSING", "CANCELED", "REFUNDED").contains(response.getData())) {
                        couponService.releaseOrder(row.getUsedOrderNo());
                    }
                } catch (RuntimeException failure) { log.warn("预占补偿等待重试 {}", row.getUsedOrderNo(), failure); }
            });
        }
    }
}
