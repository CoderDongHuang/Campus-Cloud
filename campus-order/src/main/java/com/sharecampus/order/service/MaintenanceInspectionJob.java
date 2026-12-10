package com.sharecampus.order.service;

import com.sharecampus.common.mq.MqMessage;
import com.sharecampus.order.mapper.MaintenanceInspectionPlanMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneId;

@Component
@Slf4j
@RequiredArgsConstructor
public class MaintenanceInspectionJob {
    private final MaintenanceInspectionPlanMapper plans;
    private final MaintenanceInspectionService inspections;

    @Scheduled(fixedDelayString = "${campus.maintenance.inspection-scan-delay-ms:3600000}")
    public void scanDuePlans() {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Shanghai"));
        for (var plan : plans.dueAcrossTenants(today, today.plusDays(30))) {
            MqMessage context = MqMessage.of("maintenance.inspection", plan.getId().toString());
            context.setTenantId(plan.getTenantId());
            try {
                context.withTenant(() -> inspections.generateDueForPlan(plan.getId(), today));
            } catch (RuntimeException failure) {
                log.warn("设备巡检计划扫描失败，planId={}, tenantId={}", plan.getId(), plan.getTenantId(), failure);
            }
        }
    }
}
