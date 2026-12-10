package com.sharecampus.order.service;

import com.sharecampus.common.mq.MqMessage;
import com.sharecampus.order.mapper.MaintenanceRequestMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Slf4j
@RequiredArgsConstructor
public class MaintenanceSlaJob {
    private final MaintenanceRequestMapper requests;
    private final MaintenanceService maintenance;

    @Scheduled(fixedDelayString = "${campus.maintenance.sla-scan-delay-ms:60000}")
    public void scanOverdueRequests() {
        for (var request : requests.overdueSlaAcrossTenants(java.time.LocalDateTime.now())) {
            MqMessage context = MqMessage.of("maintenance.sla", request.getId().toString());
            context.setTenantId(request.getTenantId());
            try {
                context.withTenant(() -> maintenance.escalateScheduled(request.getId()));
            } catch (RuntimeException failure) {
                log.warn("校园维修 SLA 扫描失败，requestId={}, tenantId={}", request.getId(), request.getTenantId(), failure);
            }
        }
    }
}
