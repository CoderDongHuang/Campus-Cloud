package com.sharecampus.notify.service;

import com.sharecampus.common.security.UserContext;
import com.sharecampus.notify.mapper.MessageRecordMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class NotificationDeliveryJob {
    private final MessageRecordMapper records;
    private final NotificationDeliveryService delivery;
    private final NotificationChannel channel;

    @Scheduled(fixedDelayString="${campus.notify.delivery-delay-ms:60000}")
    public void dispatch() {
        UserContext previous = UserContext.get();
        try {
            for (var record : records.pendingDeliveries(channel.type())) {
                UserContext tenant = new UserContext();
                tenant.setTenantId(record.getTenantId());
                UserContext.set(tenant);
                try { delivery.deliver(record.getId()); }
                catch (RuntimeException e) { log.warn("消息投递调度失败 recordId={}", record.getId()); }
            }
        } finally {
            if (previous == null) UserContext.clear();
            else UserContext.set(previous);
        }
    }
}
