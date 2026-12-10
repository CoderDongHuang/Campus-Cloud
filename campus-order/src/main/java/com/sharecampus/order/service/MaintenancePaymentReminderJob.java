package com.sharecampus.order.service;

import com.sharecampus.common.mq.MqMessage;
import com.sharecampus.order.mapper.MaintenancePurchaseMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;

@Component
@Slf4j
@RequiredArgsConstructor
public class MaintenancePaymentReminderJob {
    private final MaintenancePurchaseMapper purchases;
    private final MaintenanceProcurementService procurement;

    @Scheduled(fixedDelayString = "${campus.maintenance.payment-reminder-scan-delay-ms:3600000}")
    public void scanOverduePayments() {
        LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Shanghai"));
        for (var purchase : purchases.overduePaymentsAcrossTenants(today)) {
            MqMessage context = MqMessage.of("maintenance.payment-reminder", purchase.getId().toString());
            context.setTenantId(purchase.getTenantId());
            try {
                context.withTenant(() -> procurement.createOverdueReminderForScheduledJob(purchase.getId(), today));
            } catch (RuntimeException failure) {
                log.warn("采购付款逾期提醒生成失败，purchaseId={}, tenantId={}", purchase.getId(), purchase.getTenantId(), failure);
            }
        }
    }
}
