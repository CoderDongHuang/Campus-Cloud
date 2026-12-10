package com.sharecampus.notify.service;
import com.sharecampus.notify.entity.*;
import com.sharecampus.notify.mapper.*;
import com.sharecampus.common.security.*;
import com.sharecampus.common.core.exception.*;
import com.sharecampus.common.core.model.Result;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.*;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.core.io.ClassPathResource;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.PlatformTransactionManager;
import org.mybatis.spring.annotation.MapperScan;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.sharecampus.common.mybatis.MybatisPlusConfig;
import javax.sql.DataSource;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

@SpringJUnitConfig(NotifyIntegrationTest.Config.class)
class NotifyIntegrationTest {
    @Configuration
    @EnableTransactionManagement
    @MapperScan("com.sharecampus.notify.mapper")
    @Import({NotifyService.class, MybatisPlusConfig.class})
    static class Config {
        @Bean DataSource dataSource() {
            String mysqlBase = System.getProperty("campus.test.mysql.base-url");
            if (mysqlBase != null) {
                return new DriverManagerDataSource(mysqlBase + "/campus_flow_test_notify?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai",
                        "root", System.getenv("CAMPUS_TEST_MYSQL_PASSWORD"));
            }
            return new DriverManagerDataSource("jdbc:h2:mem:notify-flow;MODE=MySQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000", "sa", "");
        }
        @Bean JdbcTemplate jdbcTemplate(DataSource source) { return new JdbcTemplate(source); }
        @Bean PlatformTransactionManager transactionManager(DataSource source) { return new DataSourceTransactionManager(source); }
        @Bean org.apache.ibatis.session.SqlSessionFactory sqlSessionFactory(DataSource source, MybatisPlusConfig config) throws Exception {
            MybatisSqlSessionFactoryBean factory = new MybatisSqlSessionFactoryBean();
            factory.setDataSource(source);
            factory.setGlobalConfig(new com.baomidou.mybatisplus.core.config.GlobalConfig()
                    .setMetaObjectHandler(new com.sharecampus.common.mybatis.AutoFillMetaObjectHandler()));
            factory.setPlugins(config.mybatisPlusInterceptor());
            com.baomidou.mybatisplus.core.MybatisConfiguration configuration = new com.baomidou.mybatisplus.core.MybatisConfiguration();
            configuration.setMapUnderscoreToCamelCase(true);
            factory.setConfiguration(configuration);
            return factory.getObject();
        }

    }
    @Autowired NotifyService service;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach void prepare() {
        UserContext.clear();
        if (System.getProperty("campus.test.mysql.base-url") == null) {
            jdbc.execute("DROP ALL OBJECTS");
        } else {
            for (String table : jdbc.queryForList("SELECT table_name FROM information_schema.tables WHERE table_schema = DATABASE()", String.class)) {
                jdbc.execute("DROP TABLE `" + table + "`");
            }
        }
        new ResourceDatabasePopulator(new ClassPathResource("flow-schema.sql")).execute(jdbc.getDataSource());
        identity(7L, 3L, "STUDENT");
    }
    @AfterEach void cleanup() { UserContext.clear(); }
    private static void identity(Long userId, Long tenantId, String type) {
        UserContext context = new UserContext();
        context.setUserId(userId); context.setTenantId(tenantId); context.setUserType(type); UserContext.set(context);
    }


    private com.sharecampus.common.mq.MqMessage event(String orderNo) {
        var message=com.sharecampus.common.mq.MqMessage.of("order.paid",orderNo+":7");message.setTenantId(3L);return message;
    }
    @Test void duplicateEventCreatesOneInboxAndDifferentOrdersBothDeliver() {
        var first=event("ORD-1");service.handleInbox(first);service.handleInbox(first);service.handleInbox(event("ORD-2"));
        assertEquals(2,service.myInbox(7L,1,20).size());
        assertEquals(2,service.myMessages(7L).size());
    }
    @Test void maintenanceSlaNoticeHasActionableInboxContentAndIsIdempotent() {
        var message = com.sharecampus.common.mq.MqMessage.of("maintenance.sla", "MNT-123:7");
        message.setTenantId(3L);
        service.handleInbox(message);
        service.handleInbox(message);

        var inbox = service.myInbox(7L, 1, 20);
        assertEquals(1, inbox.size());
        assertEquals("校园维修时限提醒", inbox.get(0).getTitle());
        assertEquals("校园维修工单 MNT-123 已超出服务时限，请查看处理进度", inbox.get(0).getContent());
    }
    @Test void smsSimulationHasPersistentDeliveryReceipt() {
        var message=event("ORD-1");service.handleSms(message);service.handleSms(message);
        var records=service.myMessages(7L);assertEquals(1,records.size());assertEquals("SMS_MOCK",records.get(0).getType());
        assertTrue(service.myInbox(7L,1,20).isEmpty());
    }
    @Test void notificationTenantContextIsRestored() {
        service.handleInbox(event("ORD-1"));assertEquals(3L,UserContext.currentTenantId());
        identity(7L,4L,"STUDENT");assertTrue(service.myInbox(7L,1,20).isEmpty());
    }

}
