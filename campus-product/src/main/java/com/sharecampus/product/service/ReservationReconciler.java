package com.sharecampus.product.service;
import com.sharecampus.product.mapper.ServiceReservationMapper;
import com.sharecampus.product.feign.ReservationOrderClient;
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
    private final ServiceReservationMapper mapper;
    private final ReservationOrderClient orderClient;
    private final ReservationService reservationService;
    @Scheduled(fixedDelayString = "${campus.reservation.retry-delay-ms:60000}")
    public void reconcile() {
        for (var row : mapper.staleHolds()) {
            MqMessage context = MqMessage.of("reservation.reconcile", row.getOrderNo());
            context.setTenantId(row.getTenantId());
            context.withTenant(() -> {
                try {
                    var response = orderClient.state(row.getOrderNo());
                    if (response.getCode() == 200 && java.util.List.of("MISSING", "CANCELED", "REFUNDED").contains(response.getData())) {
                        reservationService.release(row.getOrderNo());
                    }
                } catch (RuntimeException failure) { log.warn("预占补偿等待重试 {}", row.getOrderNo(), failure); }
            });
        }
    }
}
