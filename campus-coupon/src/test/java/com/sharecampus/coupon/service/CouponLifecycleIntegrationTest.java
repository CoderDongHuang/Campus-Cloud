package com.sharecampus.coupon.service;
import com.sharecampus.coupon.entity.*;
import com.sharecampus.coupon.mapper.*;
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

@SpringJUnitConfig(CouponLifecycleIntegrationTest.Config.class)
class CouponLifecycleIntegrationTest {
    @Configuration
    @EnableTransactionManagement
    @MapperScan("com.sharecampus.coupon.mapper")
    @Import({CouponService.class, MybatisPlusConfig.class})
    static class Config {
        @Bean com.sharecampus.common.mq.MqSender sender() { return mock(com.sharecampus.common.mq.MqSender.class); }
        @Bean DataSource dataSource() {
            String mysqlBase = System.getProperty("campus.test.mysql.base-url");
            if (mysqlBase != null) {
                return new DriverManagerDataSource(mysqlBase + "/campus_flow_test_coupon?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai",
                        "root", System.getenv("CAMPUS_TEST_MYSQL_PASSWORD"));
            }
            return new DriverManagerDataSource("jdbc:h2:mem:coupon-flow;MODE=MySQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000", "sa", "");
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
        @Bean org.springframework.data.redis.core.StringRedisTemplate redis() { return mock(org.springframework.data.redis.core.StringRedisTemplate.class); }
    }
    @Autowired CouponService service;
    @Autowired JdbcTemplate jdbc;
    @Autowired org.springframework.data.redis.core.StringRedisTemplate redis;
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
        reset(redis);
    }
    @AfterEach void cleanup() { UserContext.clear(); }
    private static void identity(Long userId, Long tenantId, String type) {
        UserContext context = new UserContext();
        context.setUserId(userId); context.setTenantId(tenantId); context.setUserType(type); UserContext.set(context);
    }


    private void seed() {
        jdbc.update("INSERT INTO coupon_template (id,tenant_id,name,type,discount_value,total_stock,grab_type,valid_days) VALUES (1,3,'coupon','FULL_REDUCTION',5,10,'RECEIVE',7)");
        service.handleGrabSuccess(1L,7L);
    }
    private Long couponId() { return service.myCoupons("UNUSED").get(0).getId(); }
    @Test void grantDeduplicatesAndCopiesDiscountAndExpiry() {
        seed();service.handleGrabSuccess(1L,7L);
        assertEquals(1,service.myCoupons("UNUSED").size());
        var coupon=service.myCoupons("UNUSED").get(0);
        assertNotNull(coupon.getExpireTime()); assertEquals(0,new BigDecimal("5").compareTo(coupon.getDiscountValue()));
        assertEquals(9,jdbc.queryForObject("SELECT total_stock FROM coupon_template",Integer.class));
    }
    @Test void adminCreationDefaultsRequiredFieldsAndIgnoresForeignIdentity() {
        identity(7L, 3L, "ADMIN");
        CouponTemplate template = new CouponTemplate();
        template.setId(99L);
        template.setTenantId(4L);
        template.setName("后台创建券");
        template.setDiscountValue(new BigDecimal("5"));
        template.setTotalStock(1);
        template.setValidDays(7);
        service.createTemplate(template);
        assertNotEquals(99L, template.getId());
        assertEquals(3L, template.getTenantId());
        assertEquals("FULL_REDUCTION", template.getType());
        assertEquals("RECEIVE", template.getGrabType());
        service.handleGrabSuccess(template.getId(), 7L);
        service.handleGrabSuccess(template.getId(), 7L);
        assertEquals(1, service.myCoupons("UNUSED").size());
        assertEquals(0, jdbc.queryForObject("SELECT total_stock FROM coupon_template", Integer.class));
    }
    @Test void templateCreationRejectsStudentsAndInvalidAmounts() {
        CouponTemplate template = new CouponTemplate();
        assertThrows(BizException.class, () -> service.createTemplate(template));
        identity(7L, 3L, "ADMIN");
        template.setName("invalid");
        template.setDiscountValue(new BigDecimal("-1"));
        template.setTotalStock(1);
        template.setValidDays(7);
        assertThrows(BizException.class, () -> service.createTemplate(template));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM coupon_template", Integer.class));
    }
    @Test void refundReturnsUsedCouponExactlyOnceAndPreservesExpiry() {
        seed();
        Long id = couponId();
        service.lockForOrder(id, "REFUND", 7L, new BigDecimal("20"));
        var payment = com.sharecampus.common.mq.MqMessage.of("order.resource.paid", "REFUND");
        payment.setTenantId(3L);
        service.onOrder(payment);
        jdbc.update("UPDATE user_coupon SET expire_time=?", LocalDateTime.now().minusDays(1));
        service.releaseOrder("REFUND");
        service.releaseOrder("REFUND");
        assertEquals(1, service.myCoupons("EXPIRED").size());
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM coupon_use_log", Integer.class));
    }
    @Test void myCouponsEnforcesUserAndTenant() {
        seed();identity(8L,3L,"STUDENT");assertTrue(service.myCoupons(null).isEmpty());
        identity(7L,4L,"STUDENT");assertTrue(service.myCoupons(null).isEmpty());
    }
    @Test void lockRejectsAnotherOwnerExpiredOrBelowThreshold() {
        seed();Long id=couponId();
        assertThrows(BizException.class, () -> service.lockForOrder(id,"ORDER",8L,new BigDecimal("20")));
        jdbc.update("UPDATE user_coupon SET use_threshold=30");
        assertThrows(BizException.class, () -> service.lockForOrder(id,"ORDER",7L,new BigDecimal("20")));
        jdbc.update("UPDATE user_coupon SET use_threshold=0,expire_time=?",LocalDateTime.now().minusDays(1));
        assertThrows(BizException.class, () -> service.lockForOrder(id,"ORDER",7L,new BigDecimal("20")));
    }
    @Test void cancelReturnsCouponAndPaymentConsumesExactlyOnce() {
        seed();Long id=couponId();
        assertEquals(0,new BigDecimal("5").compareTo(service.lockForOrder(id,"ORD-1",7L,new BigDecimal("20"))));
        service.releaseOrder("ORD-1");service.releaseOrder("ORD-1");assertEquals(1,service.myCoupons("UNUSED").size());
        service.lockForOrder(id,"ORD-2",7L,new BigDecimal("20"));
        var message=com.sharecampus.common.mq.MqMessage.of("order.resource.paid","ORD-2");message.setTenantId(3L);
        service.onOrder(message);service.onOrder(message);assertEquals(1,service.myCoupons("USED").size());
        assertEquals(2,jdbc.queryForObject("SELECT COUNT(*) FROM coupon_use_log",Integer.class));
    }
    @Test void simultaneousCouponLocksCannotApplyToTwoOrders() throws Exception {
        seed();Long id=couponId();ExecutorService executor=Executors.newFixedThreadPool(2);
        try {
            List<Future<Boolean>> requests=new ArrayList<>();
            for(int index=0;index<2;index++) {
                String orderNo="ORD-"+index;
                requests.add(executor.submit(() -> {
                    identity(7L,3L,"STUDENT");
                    try {service.lockForOrder(id,orderNo,7L,new BigDecimal("20"));return true;}
                    catch(BizException expected) {return false;}
                    finally {UserContext.clear();}
                }));
            }
            assertNotEquals(requests.get(0).get(15,TimeUnit.SECONDS),requests.get(1).get(15,TimeUnit.SECONDS));
        } finally {executor.shutdownNow();}
    }

}
