package com.sharecampus.payment.service;
import com.sharecampus.payment.entity.*;
import com.sharecampus.payment.mapper.*;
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

@SpringJUnitConfig(PaymentFlowIntegrationTest.Config.class)
class PaymentFlowIntegrationTest {
    @Configuration
    @EnableTransactionManagement
    @MapperScan("com.sharecampus.payment.mapper")
    @Import({PaymentService.class, MybatisPlusConfig.class})
    static class Config {
        @Bean DataSource dataSource() {
            String mysqlBase = System.getProperty("campus.test.mysql.base-url");
            if (mysqlBase != null) {
                return new DriverManagerDataSource(mysqlBase + "/campus_flow_test_payment?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai",
                        "root", System.getenv("CAMPUS_TEST_MYSQL_PASSWORD"));
            }
            return new DriverManagerDataSource("jdbc:h2:mem:payment-flow;MODE=MySQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000", "sa", "");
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
        @Bean com.sharecampus.payment.channel.PaymentChannel channel() { return mock(com.sharecampus.payment.channel.PaymentChannel.class); }
        @Bean com.sharecampus.common.mq.MqSender sender() { return mock(com.sharecampus.common.mq.MqSender.class); }
        @Bean org.springframework.data.redis.core.StringRedisTemplate redis() { return mock(org.springframework.data.redis.core.StringRedisTemplate.class); }
        @Bean com.sharecampus.payment.feign.OrderPaymentClient orderClient() { return mock(com.sharecampus.payment.feign.OrderPaymentClient.class); }
    }
    @Autowired PaymentService service;
    @Autowired JdbcTemplate jdbc;
    @Autowired com.sharecampus.payment.channel.PaymentChannel channel;
    @Autowired com.sharecampus.common.mq.MqSender sender;
    @Autowired org.springframework.data.redis.core.StringRedisTemplate redis;
    @Autowired com.sharecampus.payment.feign.OrderPaymentClient orderClient;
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
        reset(channel, sender, redis, orderClient);
    }
    @AfterEach void cleanup() { UserContext.clear(); }
    private static void identity(Long userId, Long tenantId, String type) {
        UserContext context = new UserContext();
        context.setUserId(userId); context.setTenantId(tenantId); context.setUserType(type); UserContext.set(context);
    }

    private void configureMock() {
        when(orderClient.paymentInfo(anyString(),anyString(),anyString(),anyString(),anyString())).thenReturn(
            Result.success(Map.of("orderId","1","userId","7","amount","12.50")));
        when(channel.channelName()).thenReturn("mock");
        when(channel.pay(anyString(),any(),anyString())).thenReturn("MOCK-PAY");
        when(channel.refundWithId(anyString(),anyString(),any(),any(),anyString())).thenAnswer(invocation -> "MOCK-"+invocation.getArgument(0));
        when(channel.queryRefund(anyString())).thenReturn("SUCCESS");
    }
    private void completedTipOrder() {
        configureMock();
        when(orderClient.reviewInfo(anyLong(),anyString(),anyString(),anyString(),anyString())).thenReturn(
                Result.success(Map.of("orderId","1","orderNo","ORD-1","status","COMPLETED","userId","7","workerId","9")));
    }
    @Test void multipleTipsAreIndependentAndRetryReusesPayment() {
        completedTipOrder();
        var first=service.tip(1L,new BigDecimal("5"),"tip-request-00000001");
        assertEquals(first.getId(),service.tip(1L,new BigDecimal("5.00"),"tip-request-00000001").getId());
        var second=service.tip(1L,new BigDecimal("2"),"tip-request-00000002");
        assertNotEquals(first.getId(),second.getId());
        assertEquals("PAY_SUCCESS",first.getStatus());
        assertEquals("ORD-1",first.getRelatedOrderNo());
        assertThrows(BizException.class, () -> service.tip(1L,new BigDecimal("6"),"tip-request-00000001"));
        verify(sender,times(2)).send(eq(com.sharecampus.common.mq.MqConstants.SETTLEMENT_EXCHANGE),
                eq(com.sharecampus.common.mq.MqConstants.SETTLEMENT_TIP_KEY),any());
        identity(9L,3L,"WORKER");
        assertEquals(2,service.receivedTips().size());
        assertEquals(0, new BigDecimal("7.00").compareTo(new BigDecimal(service.receivedTipsSummary().get("totalAmount").toString())));
        assertEquals(java.util.Set.of("totalAmount"), service.receivedTipsSummary().keySet());
        identity(8L,3L,"WORKER");
        assertTrue(service.receivedTips().isEmpty());
        assertEquals(0, new BigDecimal(service.receivedTipsSummary().get("totalAmount").toString()).signum());
    }
    @Test void tipRequiresCompletedOwnOrderAndValidAmount() {
        completedTipOrder();
        for (String amount:List.of("0","-1","1.001","100000000"))
            assertThrows(BizException.class, () -> service.tip(1L,new BigDecimal(amount),"tip-request-00000001"));
        when(orderClient.reviewInfo(anyLong(),anyString(),anyString(),anyString(),anyString())).thenReturn(
                Result.success(Map.of("status","IN_PROGRESS","userId","7","workerId","9")));
        assertThrows(BizException.class, () -> service.tip(1L,BigDecimal.ONE,"tip-request-00000001"));
        when(orderClient.reviewInfo(anyLong(),anyString(),anyString(),anyString(),anyString())).thenReturn(
                Result.success(Map.of("status","COMPLETED","userId","8","workerId","9")));
        assertThrows(BizException.class, () -> service.tip(1L,BigDecimal.ONE,"tip-request-00000001"));
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM pay_order",Integer.class));
    }
    @Test void concurrentTipRetriesCreateOnePayment() throws Exception {
        completedTipOrder();
        ExecutorService executor=Executors.newFixedThreadPool(2);
        Callable<Long> request=() -> {
            identity(7L,3L,"STUDENT");
            try { return service.tip(1L,new BigDecimal("5"),"tip-request-concurrent").getId(); }
            finally { UserContext.clear(); }
        };
        try {
            var first=executor.submit(request); var second=executor.submit(request);
            assertEquals(first.get(15,TimeUnit.SECONDS),second.get(15,TimeUnit.SECONDS));
            assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM pay_order",Integer.class));
        } finally { executor.shutdownNow(); }
    }
    @Test void failedTipChannelRequestRetainsProviderIdOnRetry() {
        completedTipOrder();
        when(channel.pay(anyString(),any(),anyString())).thenThrow(new IllegalStateException("response lost"))
                .thenReturn("TIP-RECOVERED");
        assertThrows(IllegalStateException.class, () -> service.tip(1L,new BigDecimal("5"),"tip-request-recovered"));
        service.tip(1L,new BigDecimal("5"),"tip-request-recovered");
        var ids=org.mockito.ArgumentCaptor.forClass(String.class);
        verify(channel,times(2)).pay(ids.capture(),any(),anyString());
        assertEquals(ids.getAllValues().get(0),ids.getAllValues().get(1));
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM pay_order",Integer.class));
    }

    @Test void billingUsesPaymentAndSuccessfulRefundDatesWithTenantAndOwnerIsolation() {
        jdbc.update("INSERT INTO pay_order(id,tenant_id,pay_order_no,order_id,order_no,user_id,amount,status,pay_time,create_time) VALUES "
                + "(1,3,'PAY1',1,'ORD1',7,10.10,'PAY_SUCCESS','2026-12-31 23:59:59','2026-12-01 10:00:00'),"
                + "(2,3,'PAY2',2,'ORD2',8,99.99,'PAY_SUCCESS','2026-12-31 23:59:59','2026-12-01 10:00:00'),"
                + "(3,4,'PAY3',3,'ORD3',7,88.88,'PAY_SUCCESS','2026-12-31 23:59:59','2026-12-01 10:00:00'),"
                + "(4,3,'PAY4',4,'ORD4',7,77.77,'PAYING',NULL,'2026-12-01 10:00:00')");
        jdbc.update("INSERT INTO pay_refund(id,tenant_id,refund_no,pay_order_no,order_no,refund_amount,status,refund_time,create_time,update_time) "
                + "VALUES (1,3,'RF1','PAY1','ORD1',5.05,'REFUND_SUCCESS','2027-01-01 00:00:00','2026-12-31 23:00:00','2026-12-31 23:00:00')");
        var controller = new com.sharecampus.payment.controller.BillingController(jdbc);
        var december = controller.bills(java.time.LocalDate.of(2026,12,1),java.time.LocalDate.of(2026,12,31),"ALL",1,30).getData();
        assertEquals(new BigDecimal("10.10"), december.get("expense"));
        assertEquals(0, new BigDecimal(december.get("refund").toString()).signum());
        assertEquals(1L, december.get("total"));
        var january = controller.bills(java.time.LocalDate.of(2027,1,1),java.time.LocalDate.of(2027,1,31),"REFUND",1,1).getData();
        assertEquals(new BigDecimal("5.05"), january.get("refund"));
        assertEquals(new BigDecimal("-5.05"), january.get("netExpense"));
        assertEquals(1L, january.get("total"));
        var nextPage = controller.bills(java.time.LocalDate.of(2027,1,1),java.time.LocalDate.of(2027,1,31),"REFUND",2,1).getData();
        assertTrue(((List<?>)nextPage.get("entries")).isEmpty());
        identity(7L,3L,"WORKER");
        assertThrows(BizException.class, () -> controller.bills(java.time.LocalDate.of(2026,12,1),java.time.LocalDate.of(2026,12,31),"ALL",1,30));
    }
    @Test void mockPaymentCompletesAndRepeatedRequestReusesRow() {
        configureMock();
        var first=service.pay(1L,"ORD-1",new BigDecimal("12.50"),7L);
        var second=service.pay(1L,"ORD-1",new BigDecimal("12.50"),7L);
        assertEquals("PAY_SUCCESS",first.getStatus()); assertEquals(first.getId(),second.getId());
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM pay_order",Integer.class));
        verify(sender,times(1)).send(anyString(),anyString(),any());
    }
    @Test void repeatedRefundReturnsPersistedSuccess() {
        configureMock(); service.pay(1L,"ORD-1",new BigDecimal("12.50"),7L);
        var first=service.refund("ORD-1",new BigDecimal("12.50"),"reason");
        var second=service.refund("ORD-1",new BigDecimal("12.50"),"reason");
        assertEquals("REFUND_SUCCESS",first.getStatus()); assertEquals(first.getId(),second.getId());
        verify(channel,times(1)).refundWithId(anyString(),anyString(),any(),any(),anyString());
    }
    @Test void failedRefundRetainsSameProviderIdempotencyKey() {
        configureMock(); service.pay(1L,"ORD-1",new BigDecimal("12.50"),7L);
        when(channel.refundWithId(anyString(),anyString(),any(),any(),anyString()))
            .thenThrow(new IllegalStateException("offline")).thenReturn("MOCK-RECOVERED");
        var first=service.refund("ORD-1",new BigDecimal("12.50"),"reason");
        assertEquals("REFUND_FAILED",first.getStatus());
        var second=service.refund("ORD-1",new BigDecimal("12.50"),"reason");
        assertEquals(first.getRefundNo(),second.getRefundNo()); assertEquals("REFUND_SUCCESS",second.getStatus());
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM pay_refund",Integer.class));
    }
    @Test void mockCallbackCannotFabricateSuccess() {
        configureMock(); assertThrows(BizException.class, () -> service.handleCallback("unknown",Map.of()));
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM pay_order",Integer.class));
    }
    @Test void concurrentPaymentRequestsCreateOnePayment() throws Exception {
        configureMock();
        ExecutorService executor=Executors.newFixedThreadPool(2);
        Callable<Long> request=() -> {
            identity(7L,3L,"STUDENT");
            try { return service.pay(1L,"ORD-1",new BigDecimal("12.50"),7L).getId(); }
            finally { UserContext.clear(); }
        };
        try {
            Future<Long> first=executor.submit(request);Future<Long> second=executor.submit(request);
            assertEquals(first.get(15,TimeUnit.SECONDS),second.get(15,TimeUnit.SECONDS));
            assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM pay_order",Integer.class));
        } finally { executor.shutdownNow(); }
    }
    @Test void paymentQueryEnforcesOwnerAndTenant() {
        configureMock(); service.pay(1L,"ORD-1",new BigDecimal("12.50"),7L);
        assertThrows(BizException.class, () -> service.query("ORD-1",8L));
        identity(7L,4L,"STUDENT"); assertThrows(BizException.class, () -> service.query("ORD-1",7L));
    }

    @Test void fullyDiscountedOrderCanRefundWithoutChannelTransfer() {
        configureMock();
        when(orderClient.paymentInfo(anyString(),anyString(),anyString(),anyString(),anyString())).thenReturn(
            Result.success(Map.of("orderId","1","userId","7","amount","0.00")));
        service.pay(1L,"ORD-FREE",BigDecimal.ZERO,7L);
        assertEquals("REFUND_SUCCESS",service.refund("ORD-FREE",BigDecimal.ZERO,"cancel").getStatus());
        verify(channel,never()).refundWithId(anyString(),anyString(),any(),any(),anyString());
    }


    private PayOrder campusPayment() {
        configureMock();
        when(channel.channelName()).thenReturn("campus");
        when(channel.pay(anyString(),any(),anyString())).thenReturn("CP-1");
        return service.pay(1L,"ORD-1",new BigDecimal("12.50"),7L);
    }
    private Map<String,String> callback(PayOrder payment) {
        return Map.of("tenantId","3","tradeNo","CP-1","payOrderNo",payment.getPayOrderNo(),
                "amount","12.50","currency","CNY","status","SUCCESS");
    }
    @Test void campusCallbackAppliesOnceAndRestoresTenantIdentity() {
        PayOrder payment=campusPayment();
        assertEquals("PAY3-1",payment.getPayOrderNo());
        when(channel.parseCallback("raw","time","nonce","signature")).thenReturn(callback(payment));
        when(channel.verifyCallback(anyMap())).thenReturn(true);
        identity(99L,4L,"ADMIN");
        service.handleCampusCallback("raw","time","nonce","signature");
        service.handleCampusCallback("raw","time","nonce","signature");
        assertEquals(4L,UserContext.currentTenantId());
        assertEquals(99L,UserContext.currentUserId());
        assertEquals("PAY_SUCCESS",jdbc.queryForObject("SELECT status FROM pay_order",String.class));
        verify(sender,times(1)).send(anyString(),anyString(),any());
    }
    @Test void campusCallbackRejectsForeignTenantWrongAmountAndOrderNumber() {
        PayOrder payment=campusPayment();
        Map<String,String> params=new HashMap<>(callback(payment));
        when(channel.parseCallback(anyString(),anyString(),anyString(),anyString())).thenReturn(params);
        when(channel.verifyCallback(anyMap())).thenReturn(true);
        params.put("tenantId","4");
        assertThrows(BizException.class,()->service.handleCampusCallback("raw","time","nonce","signature"));
        params.put("tenantId","3"); params.put("amount","1.00");
        assertThrows(BizException.class,()->service.handleCampusCallback("raw","time","nonce","signature"));
        params.put("amount","12.50"); params.put("payOrderNo","WRONG");
        assertThrows(BizException.class,()->service.handleCampusCallback("raw","time","nonce","signature"));
        assertEquals("PAYING",jdbc.queryForObject("SELECT status FROM pay_order",String.class));
        verifyNoInteractions(sender);
    }
    @Test void campusCheckoutRequiresPaymentOwnership() {
        campusPayment();
        when(channel.launch("CP-1")).thenReturn(Map.of("checkoutUrl","https://school.example/pay"));
        assertEquals("https://school.example/pay",service.launch("ORD-1").get("checkoutUrl"));
        identity(8L,3L,"STUDENT");
        assertThrows(BizException.class,()->service.launch("ORD-1"));
    }

    @Test void providerSwitchKeepsHistoricalPaymentsOnOriginalChannel() {
        configureMock();
        service.pay(1L,"ORD-1",new BigDecimal("12.50"),7L);
        when(channel.channelName()).thenReturn("campus");
        assertThrows(BizException.class,()->service.refund("ORD-1",new BigDecimal("12.50"),"cancel"));
        assertThrows(BizException.class,()->service.reconciliationEvidence("ORD-1"));
        verify(channel,never()).refundWithId(anyString(),anyString(),any(),any(),anyString());
    }

}
