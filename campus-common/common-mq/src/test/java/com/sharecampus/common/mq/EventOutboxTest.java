package com.sharecampus.common.mq;

import com.sharecampus.common.security.UserContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class EventOutboxTest {
    private final DriverManagerDataSource source = new DriverManagerDataSource("jdbc:h2:mem:outbox;MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", "");
    private final JdbcTemplate jdbc = new JdbcTemplate(source);
    private final RabbitTemplate rabbit = mock(RabbitTemplate.class);
    private final EventOutbox outbox = new EventOutbox(jdbc, rabbit);

    @BeforeEach void prepare() {
        jdbc.execute("DROP ALL OBJECTS");
        jdbc.execute("CREATE TABLE event_outbox (message_id VARCHAR(64) PRIMARY KEY, tenant_id BIGINT, exchange_name VARCHAR(100), routing_key VARCHAR(100), payload TEXT, delay_ms INT, delivered INT DEFAULT 0, created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)");
        UserContext identity = new UserContext();
        identity.setTenantId(3L);
        UserContext.set(identity);
    }
    @AfterEach void clear() { UserContext.clear(); }

    @Test void rollbackDoesNotLeaveAnEvent() {
        new TransactionTemplate(new DataSourceTransactionManager(source)).executeWithoutResult(status -> {
            outbox.enqueue("exchange", "route", MqMessage.of("type", "data"), 0);
            status.setRollbackOnly();
        });
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM event_outbox", Integer.class));
        verifyNoInteractions(rabbit);
    }

    @Test void brokerFailureKeepsPendingEventUntilConfirmedRetry() {
        outbox.enqueue("exchange", "route", MqMessage.of("type", "data"), 1000);
        doThrow(new IllegalStateException("offline")).when(rabbit).convertAndSend(anyString(), anyString(), any(Object.class),
                any(org.springframework.amqp.core.MessagePostProcessor.class), any(CorrelationData.class));
        outbox.dispatch();
        assertEquals(0, jdbc.queryForObject("SELECT delivered FROM event_outbox", Integer.class));
        reset(rabbit);
        doAnswer(invocation -> {
            CorrelationData correlation = invocation.getArgument(4);
            correlation.getFuture().complete(new CorrelationData.Confirm(true, null));
            return null;
        }).when(rabbit).convertAndSend(anyString(), anyString(), any(Object.class),
                any(org.springframework.amqp.core.MessagePostProcessor.class), any(CorrelationData.class));
        outbox.dispatch();
        outbox.dispatch();
        assertEquals(1, jdbc.queryForObject("SELECT delivered FROM event_outbox", Integer.class));
        verify(rabbit, times(1)).convertAndSend(anyString(), anyString(), any(Object.class),
                any(org.springframework.amqp.core.MessagePostProcessor.class), any(CorrelationData.class));
    }

    @Test void eventTenantRestoredEvenWhenConsumerThrows() {
        UserContext previous = UserContext.get();
        MqMessage event = MqMessage.of("type", "data");
        event.setTenantId(4L);
        assertThrows(IllegalStateException.class, () -> event.withTenant(() -> {
            assertEquals(4L, UserContext.currentTenantId());
            throw new IllegalStateException("retry");
        }));
        assertSame(previous, UserContext.get());
        assertEquals(3L, UserContext.currentTenantId());
    }
}
