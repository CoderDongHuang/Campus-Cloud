package com.sharecampus.product.service;

import com.sharecampus.common.mq.*;
import com.sharecampus.common.security.UserContext;
import com.sharecampus.product.entity.ProductSpu;
import com.sharecampus.common.mybatis.MybatisPlusConfig;
import java.util.Map;
import javax.sql.DataSource;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringJUnitConfig(ProductCommandIntegrationTest.Config.class)
class ProductCommandIntegrationTest {
    @Configuration
    @Import({ReservationIntegrationTest.Config.class, ProductCommandService.class})
    static class Config {
        @Bean MqSender sender(JdbcTemplate jdbc) {
            MqSender sender = mock(MqSender.class);
            doAnswer(call -> {
                MqMessage message = call.getArgument(2);
                jdbc.update("INSERT INTO event_outbox(message_id,payload) VALUES (?,?)", message.getMessageId(), message.getData());
                return null;
            }).when(sender).send(anyString(), anyString(), any(MqMessage.class));
            return sender;
        }
    }
    @Autowired JdbcTemplate jdbc;
    @Autowired ProductCommandService commands;
    @Autowired MqSender sender;
    @BeforeEach void prepare() {
        jdbc.execute("DROP ALL OBJECTS");
        new org.springframework.jdbc.datasource.init.ResourceDatabasePopulator(
                new org.springframework.core.io.ClassPathResource("flow-schema.sql")).execute(jdbc.getDataSource());
        jdbc.execute("CREATE TABLE event_outbox(message_id VARCHAR(64) PRIMARY KEY,payload CLOB)");
        UserContext context = new UserContext(); context.setUserId(1L); context.setTenantId(3L);
        context.setUserType("ADMIN"); UserContext.set(context);
        jdbc.update("INSERT INTO product_spu(id,tenant_id,category_id,name,status) VALUES(11,3,1,'original',1)");
    }
    @AfterEach void clear() { UserContext.clear(); clearInvocations(sender); }
    @Test void partialUpdatePublishesFullCommittedSnapshot() {
        ProductSpu patch = new ProductSpu(); patch.setId(11L); patch.setDescription("updated");
        commands.updateSpu(patch);
        String payload = jdbc.queryForObject("SELECT payload FROM event_outbox", String.class);
        assertTrue(payload.contains("original")); assertTrue(payload.contains("updated"));
    }
    @Test void outboxFailureRollsBackProductChange() {
        jdbc.execute("DROP TABLE event_outbox");
        ProductSpu patch = new ProductSpu(); patch.setId(11L); patch.setName("should rollback");
        assertThrows(Exception.class, () -> commands.updateSpu(patch));
        assertEquals("original", jdbc.queryForObject("SELECT name FROM product_spu WHERE id=11", String.class));
    }
    @Test void rebuildIsTenantScopedAndUsesCursor() {
        jdbc.update("INSERT INTO product_spu(id,tenant_id,category_id,name,status) VALUES(12,4,1,'foreign',1)");
        Map<String,Object> page = commands.rebuildSearch(0, 1);
        assertEquals(1, page.get("count")); assertEquals(11L, page.get("nextId"));
        assertEquals(0, commands.rebuildSearch(11, 10).get("count"));
    }
}
