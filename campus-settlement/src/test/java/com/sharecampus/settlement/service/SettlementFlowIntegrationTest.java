package com.sharecampus.settlement.service;
import com.sharecampus.settlement.entity.*;
import com.sharecampus.settlement.mapper.*;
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

@SpringJUnitConfig(SettlementFlowIntegrationTest.Config.class)
class SettlementFlowIntegrationTest {
    @Configuration
    @EnableTransactionManagement
    @MapperScan("com.sharecampus.settlement.mapper")
    @Import({SettlementService.class, ReconciliationService.class, MybatisPlusConfig.class})
    static class Config {
        @Bean DataSource dataSource() {
            String mysqlBase = System.getProperty("campus.test.mysql.base-url");
            if (mysqlBase != null) {
                return new DriverManagerDataSource(mysqlBase + "/campus_flow_test_settlement?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai",
                        "root", System.getenv("CAMPUS_TEST_MYSQL_PASSWORD"));
            }
            return new DriverManagerDataSource("jdbc:h2:mem:settlement-flow;MODE=MySQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000", "sa", "");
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
        @Bean com.sharecampus.settlement.feign.PaymentReconciliationClient payment() { return mock(com.sharecampus.settlement.feign.PaymentReconciliationClient.class); }
        @Bean PayoutChannel payout() { return mock(PayoutChannel.class); }
        @Bean com.sharecampus.settlement.feign.CompletedOrderClient orders() { return mock(com.sharecampus.settlement.feign.CompletedOrderClient.class); }
    }
    @Autowired SettlementService service;
    @Autowired JdbcTemplate jdbc;
    @Autowired PayoutChannel payout;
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
        reset(payout, payment, orders);
        when(orders.completed(anyLong())).thenReturn(Result.success(List.of()));
    }
    @AfterEach void cleanup() { UserContext.clear(); }
    private static void identity(Long userId, Long tenantId, String type) {
        UserContext context = new UserContext();
        context.setUserId(userId); context.setTenantId(tenantId); context.setUserType(type); UserContext.set(context);
    }

    private void seedWallet() {
        jdbc.update("INSERT INTO worker_wallet (user_id,tenant_id,available_amount) VALUES (7,3,100)");
        when(payout.name()).thenReturn("MOCK");
    }
    @ParameterizedTest @ValueSource(strings={"0","-1","1.001"})
    void rejectsInvalidWithdrawals(String amount) {
        assertThrows(BizException.class, () -> service.applyWithdraw(7L,new BigDecimal(amount)));
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM withdraw_apply",Integer.class));
    }
    @Test void rejectionUnfreezesExactlyOnce() {
        seedWallet();
        var application=service.applyWithdraw(7L,new BigDecimal("40"));
        service.rejectWithdraw(application.getId(),"审核驳回");
        service.rejectWithdraw(application.getId(),"重复请求");
        assertEquals(0,new BigDecimal("100").compareTo(service.myWallet(7L).getAvailableAmount()));
        assertEquals(0,BigDecimal.ZERO.compareTo(service.myWallet(7L).getFrozenAmount()));
        assertEquals(2,service.ledgerList(7L).size());
    }
    @Test void payoutFailureCanRetryWithoutDoubleDebit() {
        seedWallet();
        var application=service.applyWithdraw(7L,new BigDecimal("40"));
        when(payout.transfer(anyString(),eq(7L),any())).thenThrow(new IllegalStateException("offline")).thenReturn("MOCK-PAID");
        service.approveWithdraw(application.getId());
        assertEquals("FAILED",service.withdrawals(7L).get(0).getStatus());
        assertEquals(0,new BigDecimal("40").compareTo(service.myWallet(7L).getFrozenAmount()));
        service.approveWithdraw(application.getId()); service.approveWithdraw(application.getId());
        assertEquals("PAID",service.withdrawals(7L).get(0).getStatus());
        assertEquals(0,new BigDecimal("40").compareTo(service.myWallet(7L).getWithdrawnAmount()));
        assertEquals(2,service.ledgerList(7L).size());
        verify(payout,times(2)).transfer(anyString(),eq(7L),any());
    }
    @Test void duplicateSettlementAndDailyRunCreditOnce() {
        service.createSettlement(100L,"ORD-100",7L,new BigDecimal("100"),1L);
        service.createSettlement(100L,"ORD-100",7L,new BigDecimal("100"),1L);
        jdbc.update("UPDATE settlement_order SET create_time=?",LocalDateTime.now().minusDays(2));
        service.dailySettlement(); service.dailySettlement();
        assertEquals(0,new BigDecimal("85").compareTo(service.myWallet(7L).getAvailableAmount()));
        assertEquals(0,BigDecimal.ZERO.compareTo(service.myWallet(7L).getPendingAmount()));
        assertEquals(2,service.ledgerList(7L).size());
    }
    @Test void concurrentWithdrawalsCannotOverspend() throws Exception {
        seedWallet();
        ExecutorService executor=Executors.newFixedThreadPool(2);
        CountDownLatch start=new CountDownLatch(1);
        Callable<Boolean> withdraw=() -> {
            identity(7L,3L,"WORKER");
            try { start.await(); service.applyWithdraw(7L,new BigDecimal("80")); return true; }
            catch(BizException expected) { return false; }
            finally { UserContext.clear(); }
        };
        try {
            Future<Boolean> first=executor.submit(withdraw); Future<Boolean> second=executor.submit(withdraw); start.countDown();
            assertNotEquals(first.get(15,TimeUnit.SECONDS),second.get(15,TimeUnit.SECONDS));
            assertEquals(0,new BigDecimal("20").compareTo(service.myWallet(7L).getAvailableAmount()));
            assertEquals(1,service.withdrawals(7L).size());
        } finally { executor.shutdownNow(); }
    }
    @Test void anotherTenantCannotReadOrWithdrawWallet() {
        seedWallet(); identity(8L,4L,"WORKER");
        assertThrows(BizException.class, () -> service.applyWithdraw(7L,BigDecimal.ONE));
        assertTrue(service.withdrawals(7L).isEmpty());
    }

    @Autowired ReconciliationService reconciliation;
    @Autowired com.sharecampus.settlement.feign.PaymentReconciliationClient payment;
    @Autowired com.sharecampus.settlement.feign.CompletedOrderClient orders;

    @Test void missingSettlementIsRepairedOnlyWithMatchingPaymentAndCreditsOnce() {
        var completed = new com.sharecampus.settlement.feign.CompletedOrderClient.CompletedOrder(8L, "MISSING", 7L, new BigDecimal("10"), 1L);
        when(orders.completed(0)).thenReturn(Result.success(List.of(completed)));
        when(payment.evidence("MISSING")).thenReturn(Result.success(Map.of("status", "PAY_SUCCESS", "channelStatus", "SUCCESS", "amount", "9")));
        reconciliation.checkCurrentTenant();
        assertEquals("OPEN", reconciliation.issues().get(0).get("status"));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM settlement_order", Integer.class));
        when(payment.evidence("MISSING")).thenReturn(Result.success(Map.of("status", "PAY_SUCCESS", "channelStatus", "SUCCESS", "amount", "10")));
        reconciliation.checkCurrentTenant();
        reconciliation.checkCurrentTenant();
        assertEquals("RESOLVED", reconciliation.issues().get(0).get("status"));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM settlement_order", Integer.class));
        assertEquals(0, new BigDecimal("8.50").compareTo(service.myWallet(7L).getPendingAmount()));
    }

    @Test void scheduledScanIncludesTenantsWithoutAnySettlementAndRestoresContext() {
        when(orders.tenants()).thenReturn(Result.success(List.of(4L)));
        reconciliation.reconciliationCheck();
        assertEquals(3L, AccessGuard.tenantId());
        verify(orders).completed(0);
    }
    @Test void reconciliationPersistsDifferencesAndResolvesAfterCorrection() {
        service.createSettlement(1L,"ORD-1",7L,new BigDecimal("10.00"),1L);
        when(payment.evidence("ORD-1")).thenReturn(Result.success(Map.of("status","PAY_SUCCESS","channelStatus","SUCCESS","amount","9.00")));
        reconciliation.checkCurrentTenant();
        reconciliation.checkCurrentTenant();
        assertEquals(1,reconciliation.issues().size());
        assertEquals("OPEN",reconciliation.issues().get(0).get("status"));
        when(payment.evidence("ORD-1")).thenReturn(Result.success(Map.of("status","PAY_SUCCESS","channelStatus","SUCCESS","amount","10.00")));
        reconciliation.checkCurrentTenant();
        assertEquals("RESOLVED",reconciliation.issues().get(0).get("status"));
        identity(7L,4L,"WORKER");
        assertTrue(reconciliation.issues().isEmpty());
    }

}
