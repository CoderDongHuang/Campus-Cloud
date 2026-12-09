package com.sharecampus.settlement.service;
import com.sharecampus.common.mq.MqMessage;
import com.sharecampus.settlement.mapper.SettlementOrderMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.scheduling.annotation.*;
@Component
@EnableScheduling
@RequiredArgsConstructor
@Slf4j
public class SettlementSchedule {
    private final SettlementService service;
    private final SettlementOrderMapper mapper;
    @Scheduled(cron = "0 0 2 * * *", zone = "Asia/Shanghai")
    @com.xxl.job.core.handler.annotation.XxlJob("dailySettlement")
    public void settle() {
        for (Long tenant : mapper.tenantsWithPending()) {
            MqMessage context = MqMessage.of("settlement.daily", "");
            context.setTenantId(tenant);
            try { context.withTenant(service::dailySettlement); }
            catch (RuntimeException failure) { log.error("租户结算失败 tenant={}", tenant, failure); }
        }
    }
}
