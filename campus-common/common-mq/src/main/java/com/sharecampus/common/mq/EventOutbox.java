package com.sharecampus.common.mq;

import cn.hutool.json.JSONUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Events commit with business rows and retry until broker confirmation. */
@Slf4j
@Component
@EnableScheduling
@RequiredArgsConstructor
@ConditionalOnProperty(name = "campus.events.outbox-enabled", havingValue = "true")
public class EventOutbox {
    private final JdbcTemplate jdbcTemplate;
    private final RabbitTemplate rabbitTemplate;

    public void enqueue(String exchange, String routingKey, MqMessage message, int delayMs) {
        jdbcTemplate.update("INSERT INTO event_outbox (message_id, tenant_id, exchange_name, routing_key, payload, delay_ms) VALUES (?, ?, ?, ?, ?, ?)",
                message.getMessageId(), message.getTenantId() == null ? 0L : message.getTenantId(), exchange, routingKey, JSONUtil.toJsonStr(message), delayMs);
    }

    @Scheduled(fixedDelayString = "${campus.events.retry-delay-ms:5000}")
    public void dispatch() {
        var events = jdbcTemplate.queryForList("SELECT * FROM event_outbox WHERE delivered = 0 ORDER BY created_at LIMIT 100");
        for (var event : events) {
            String messageId = event.get("message_id").toString();
            try {
                var correlation = new org.springframework.amqp.rabbit.connection.CorrelationData(messageId);
                rabbitTemplate.convertAndSend(event.get("exchange_name").toString(), event.get("routing_key").toString(),
                        JSONUtil.toBean(event.get("payload").toString(), MqMessage.class), message -> {
                            message.getMessageProperties().setMessageId(messageId);
                            message.getMessageProperties().setDeliveryMode(org.springframework.amqp.core.MessageDeliveryMode.PERSISTENT);
                            int delay = ((Number) event.get("delay_ms")).intValue();
                            if (delay > 0) message.getMessageProperties().setExpiration(String.valueOf(delay));
                            return message;
                        }, correlation);
                var confirmation = correlation.getFuture().get(5, java.util.concurrent.TimeUnit.SECONDS);
                if (!confirmation.isAck() || correlation.getReturned() != null) {
                    throw new IllegalStateException("Broker 未确认事件路由成功");
                }
                jdbcTemplate.update("UPDATE event_outbox SET delivered = 1 WHERE message_id = ? AND tenant_id = ?", messageId, event.get("tenant_id"));
            } catch (Exception exception) {
                log.warn("事件投递失败，等待重试 messageId={}", messageId, exception);
            }
        }
    }
}
