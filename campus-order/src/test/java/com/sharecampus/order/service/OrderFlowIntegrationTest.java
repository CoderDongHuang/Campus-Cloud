package com.sharecampus.order.service;
import com.sharecampus.order.entity.*;
import com.sharecampus.order.entity.Order;
import com.sharecampus.order.mapper.*;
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

@SpringJUnitConfig(OrderFlowIntegrationTest.Config.class)
class OrderFlowIntegrationTest {
    @Configuration
    @EnableTransactionManagement
    @MapperScan("com.sharecampus.order.mapper")
    @Import({OrderService.class, MybatisPlusConfig.class})
    static class Config {
        @Bean DataSource dataSource() {
            String mysqlBase = System.getProperty("campus.test.mysql.base-url");
            if (mysqlBase != null) {
                return new DriverManagerDataSource(mysqlBase + "/campus_flow_test_order?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai",
                        "root", System.getenv("CAMPUS_TEST_MYSQL_PASSWORD"));
            }
            return new DriverManagerDataSource("jdbc:h2:mem:order-flow;MODE=MySQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000", "sa", "");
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
        @Bean com.sharecampus.order.feign.TenantPolicyClient policy() { return mock(com.sharecampus.order.feign.TenantPolicyClient.class); }
        @Bean com.sharecampus.order.feign.ProductOrderClient product() { return mock(com.sharecampus.order.feign.ProductOrderClient.class); }
        @Bean com.sharecampus.order.feign.OrderResourceClient resources() { return mock(com.sharecampus.order.feign.OrderResourceClient.class); }
        @Bean com.sharecampus.order.feign.CouponOrderClient coupons() { return mock(com.sharecampus.order.feign.CouponOrderClient.class); }
        @Bean com.sharecampus.order.feign.UserOrderClient users() { return mock(com.sharecampus.order.feign.UserOrderClient.class); }
        @Bean com.sharecampus.order.feign.PaymentRefundClient refunds() { return mock(com.sharecampus.order.feign.PaymentRefundClient.class); }
        @Bean com.sharecampus.order.OrderIdGenerator ids() { return mock(com.sharecampus.order.OrderIdGenerator.class); }
        @Bean org.springframework.data.redis.core.StringRedisTemplate redis() { return mock(org.springframework.data.redis.core.StringRedisTemplate.class); }
        @Bean com.sharecampus.common.mq.MqSender sender() { return mock(com.sharecampus.common.mq.MqSender.class); }
    }
    @Autowired OrderService service;
    @Autowired JdbcTemplate jdbc;
    @Autowired com.sharecampus.order.feign.TenantPolicyClient policy;
    @Autowired com.sharecampus.order.feign.ProductOrderClient product;
    @Autowired com.sharecampus.order.feign.OrderResourceClient resources;
    @Autowired com.sharecampus.order.feign.CouponOrderClient coupons;
    @Autowired com.sharecampus.order.feign.UserOrderClient users;
    @Autowired com.sharecampus.order.feign.PaymentRefundClient refunds;
    @Autowired com.sharecampus.order.OrderIdGenerator ids;
    @Autowired org.springframework.data.redis.core.StringRedisTemplate redis;
    @Autowired com.sharecampus.common.mq.MqSender sender;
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
        reset(policy,product,resources,coupons,users,refunds,ids,redis,sender);
        when(users.workerEligible(anyLong())).thenReturn(Result.success());
    }
    @AfterEach void cleanup() { UserContext.clear(); }
    private static void identity(Long userId, Long tenantId, String type) {
        UserContext context = new UserContext();
        context.setUserId(userId); context.setTenantId(tenantId); context.setUserType(type); UserContext.set(context);
    }


    private void seed(String status) {
        jdbc.update("INSERT INTO t_order (order_id,tenant_id,order_no,user_id,spu_id,sku_id,worker_id,status,actual_amount) VALUES (1,3,'ORD-1',7,1,2,9,?,12.50)",status);
        java.util.concurrent.atomic.AtomicLong id = new java.util.concurrent.atomic.AtomicLong(100);
        when(ids.nextId()).thenAnswer(invocation -> id.incrementAndGet());
    }
    @Test void paidAcceptedSubmittedAndConfirmedOnlySettlesAfterAcceptance() {
        seed("PENDING_PAY");
        service.pay("ORD-1"); service.pay("ORD-1");
        service.accept("ORD-1",9L);
        service.complete("ORD-1",9L);
        assertEquals("WAIT_CONFIRM",service.getByOrderNo("ORD-1").getStatus());
        verify(sender,never()).send(eq("settlement.exchange"),anyString(),any());
        service.confirm("ORD-1",7L); service.confirm("ORD-1",7L);
        assertEquals("COMPLETED",service.getByOrderNo("ORD-1").getStatus());
        verify(sender,times(1)).send(eq("settlement.exchange"),anyString(),any());
    }
    @Test void anotherStudentCannotConfirmAndPaidOrderCannotCancel() {
        seed("WAIT_CONFIRM");
        assertThrows(BizException.class, () -> service.confirm("ORD-1",8L));
        assertThrows(BizException.class, () -> service.cancel("ORD-1","cancel",7L));
    }
    @Test void latePaymentCreatesAutomaticRefundAndDuplicateEventIsSafe() {
        seed("CANCELED");
        service.pay("ORD-1"); service.pay("ORD-1");
        assertEquals("REFUNDING",service.getByOrderNo("ORD-1").getStatus());
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM t_order_refund WHERE status='AUTO'",Integer.class));
    }
    @Test void failedRefundKeepsOrderRefundingAndRetryCompletesOnce() {
        seed("PENDING_ACCEPT"); service.applyRefund("ORD-1",7L);
        Long id=service.pendingRefunds().get(0).getRefundId();
        when(refunds.refund(anyMap())).thenReturn(Result.success(Map.of("status","REFUND_FAILED")),Result.success(Map.of("status","REFUND_SUCCESS")));
        service.approveRefund(id);
        assertEquals("REFUNDING",service.getByOrderNo("ORD-1").getStatus());
        assertEquals("FAILED",service.pendingRefunds().get(0).getStatus());
        service.approveRefund(id); service.approveRefund(id);
        assertEquals("REFUNDED",service.getByOrderNo("ORD-1").getStatus());
        verify(refunds,times(2)).refund(anyMap());
    }
    @Test void workerPoolAndAdminListsHaveCorrectScope() {
        seed("PENDING_ACCEPT");
        jdbc.update("INSERT INTO t_order (order_id,tenant_id,order_no,user_id,spu_id,sku_id,worker_id,status,actual_amount) VALUES (2,3,'ORD-2',8,1,2,10,'IN_PROGRESS',12.50),(3,4,'OTHER',7,1,2,9,'PENDING_ACCEPT',12.50)");
        assertEquals(1,service.workOrders(true,null,1,20,9L).size());
        assertEquals(1,service.workOrders(false,null,1,20,10L).size());
        assertEquals(2,service.adminOrders(null,1,20).size());
        assertEquals(1,service.myOrders(null,1,20,7L).size());
    }
    @Test void creationUsesLockedQuoteAndDiscardsInjectedFields() {
        when(policy.active()).thenReturn(Result.success(java.util.Map.of("maxOrders", 1000, "maxWorkers", 100)));
        when(users.address(4L)).thenReturn(Result.success(Map.of("contactName","student")));
        when(product.detail(anyLong(),anyString())).thenReturn(Result.success(Map.of("spu",Map.of("status",1,"categoryId",5),"skus",List.of(Map.of("id","2","price","20.00","stock",1)))));
        when(resources.reserve(anyMap())).thenReturn(Result.success(Map.of("unitPrice","18.00")));
        when(coupons.lock(anyMap())).thenReturn(Result.success(new BigDecimal("3.00")));
        java.util.concurrent.atomic.AtomicLong id=new java.util.concurrent.atomic.AtomicLong(100);
        when(ids.nextId()).thenAnswer(invocation -> id.incrementAndGet()); when(ids.nextOrderNo()).thenReturn("NEW-1");
        Order input=new Order(); input.setSpuId(1L);input.setSkuId(2L);input.setAddressId(4L);
        input.setAppointmentTime(LocalDateTime.now().plusDays(1));input.setCouponId(6L);
        input.setWorkerId(666L);input.setPaidTime(LocalDateTime.now());input.setActualAmount(BigDecimal.ONE);
        var order=service.createOrder(input,7L,3L);
        assertNull(order.getWorkerId());assertNull(order.getPaidTime());assertEquals("PENDING_PAY",order.getStatus());
        assertEquals(0,new BigDecimal("15.00").compareTo(order.getActualAmount()));
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM t_order_snapshot WHERE tenant_id=3",Integer.class));
        assertNotNull(service.detail("NEW-1",7L,"STUDENT").get("snapshot"));
    }
    @Test void simultaneousAcceptHasExactlyOneWinner() throws Exception {
        seed("PENDING_ACCEPT");
        ExecutorService executor=Executors.newFixedThreadPool(2);
        Callable<Boolean> accept=() -> {
            identity(9L,3L,"WORKER");
            try { service.accept("ORD-1",9L); return true; }
            catch (BizException expected) { return false; }
            finally { UserContext.clear(); }
        };
        try {
            Future<Boolean> first=executor.submit(accept);Future<Boolean> second=executor.submit(accept);
            assertNotEquals(first.get(15,TimeUnit.SECONDS),second.get(15,TimeUnit.SECONDS));
        } finally {executor.shutdownNow();}
    }

    @Test void monthlyQuotaAndTenantMismatchBlockCreationBeforeRemoteReservations() {
        seed("PENDING_PAY");
        when(policy.active()).thenReturn(Result.success(Map.of("maxOrders",1,"maxWorkers",100)));
        assertThrows(BizException.class, () -> service.createOrder(new Order(),7L,3L));
        assertThrows(BizException.class, () -> service.createOrder(new Order(),7L,4L));
        verifyNoInteractions(resources);
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM t_order",Integer.class));
    }
    @Test void uncertifiedWorkerCannotAccept() {
        seed("PENDING_ACCEPT");
        when(users.workerEligible(9L)).thenReturn(Result.fail(403,"uncertified"));
        assertThrows(BizException.class, () -> service.accept("ORD-1",9L));
        assertEquals("PENDING_ACCEPT",service.getByOrderNo("ORD-1").getStatus());
    }

}
