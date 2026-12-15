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
    @Import({SettlementService.class, PayoutAccountService.class, ReconciliationService.class, MybatisPlusConfig.class})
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
    @Autowired PayoutAccountService accounts;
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
    @Test void incomeSummaryGroupsArrivalDatesAndKeepsLifetimeTotals() {
        identity(7L, 3L, "WORKER");
        jdbc.update("INSERT INTO wallet_ledger (id,tenant_id,user_id,event_key,type,amount,available_after,frozen_after,pending_after,create_time) VALUES "
                + "(1,3,7,'SETTLE:1','AVAILABLE',85,85,0,0,'2026-12-06 10:00:00'),"
                + "(2,3,7,'TIP:1','TIP',5,90,0,0,'2026-12-07 11:00:00'),"
                + "(3,3,7,'FREEZE:1','FREEZE',1,89,1,0,'2026-12-07 12:00:00'),"
                + "(4,4,7,'TIP:2','TIP',99,99,0,0,'2026-12-07 11:00:00'),"
                + "(5,3,8,'TIP:3','TIP',99,99,0,0,'2026-12-07 11:00:00')");
        var summary = service.incomeSummary("week", null, null);
        assertEquals(0, new BigDecimal("90").compareTo((BigDecimal) summary.get("totalAmount")));
        assertEquals(2, ((List<?>) summary.get("rows")).size());
        var filtered = service.incomeSummary("day", java.time.LocalDate.of(2026,12,7), java.time.LocalDate.of(2026,12,7));
        assertEquals(0, new BigDecimal("5").compareTo((BigDecimal) filtered.get("tipAmount")));
        assertEquals(0, ((BigDecimal) filtered.get("serviceAmount")).signum());
        assertEquals(0, new BigDecimal("90").compareTo((BigDecimal) filtered.get("lifetimeTotalAmount")));
        for (String period : List.of("day", "month", "year"))
            assertEquals(0, new BigDecimal("90").compareTo((BigDecimal) service.incomeSummary(period,null,null).get("totalAmount")));
    }
    @Test void incomeBillsPageServiceEntriesAndKeepTipsAggregated() {
        identity(7L, 3L, "WORKER");
        jdbc.update("INSERT INTO settlement_order (id,tenant_id,order_id,order_no,user_id,total_amount,platform_commission,worker_amount,status) VALUES "
                + "(1,3,101,'ORD-101',7,100,15,85,'SETTLED'),(2,3,102,'ORD-102',7,20,3,17,'SETTLED')");
        jdbc.update("INSERT INTO wallet_ledger (id,tenant_id,user_id,event_key,type,amount,available_after,frozen_after,pending_after,create_time) VALUES "
                + "(1,3,7,'SETTLE:101','AVAILABLE',85,85,0,0,'2026-12-01 00:00:00'),"
                + "(2,3,7,'SETTLE:102','AVAILABLE',17,102,0,0,'2026-12-31 23:59:59'),"
                + "(3,3,7,'TIP:private-payment','TIP',5,107,0,0,'2026-12-31 23:59:59'),"
                + "(4,3,7,'SETTLE:103','AVAILABLE',1,108,0,0,'2027-01-01 00:00:00'),"
                + "(5,4,7,'SETTLE:104','AVAILABLE',99,99,0,0,'2026-12-01 00:00:00'),"
                + "(6,3,8,'SETTLE:105','AVAILABLE',99,99,0,0,'2026-12-01 00:00:00')");
        var from = java.time.LocalDate.of(2026, 12, 1);
        var to = java.time.LocalDate.of(2026, 12, 31);
        var first = service.incomeBills(from, to, 1, 1);
        assertEquals(2L, first.get("total"));
        assertEquals(0, new BigDecimal("107").compareTo((BigDecimal) first.get("totalAmount")));
        assertEquals(0, new BigDecimal("5").compareTo((BigDecimal) first.get("tipAmount")));
        var entries = (List<?>) first.get("entries");
        assertEquals(1, entries.size());
        assertEquals("ORD-102", ((Map<?, ?>) entries.get(0)).get("orderNo"));
        var second = (List<?>) service.incomeBills(from, to, 2, 1).get("entries");
        assertEquals("ORD-101", ((Map<?, ?>) second.get(0)).get("orderNo"));
        assertFalse(first.toString().contains("private-payment"));
        assertTrue(((List<?>) service.incomeBills(from, to, 3, 1).get("entries")).isEmpty());
        assertThrows(BizException.class, () -> service.incomeBills(to, from, 1, 30));
        assertThrows(BizException.class, () -> service.incomeBills(from, to, 0, 30));
        identity(7L, 3L, "STUDENT");
        assertThrows(BizException.class, () -> service.incomeBills(from, to, 1, 30));
    }
    @Test void boundWithdrawalsFreezeOnceAndApprovalWaitsForActualPayout() {
        seedWallet();
        identity(7L,3L,"WORKER");
        accounts.bind(new PayoutAccountService.AccountInput("BANK","张师傅","6222000011112222333","工商银行"));
        accounts.bind(new PayoutAccountService.AccountInput("ALIPAY","张师傅","18800003101",""));
        accounts.bind(new PayoutAccountService.AccountInput("WECHAT","张师傅","worker_2026",""));
        assertEquals(3,accounts.accounts().size());
        assertTrue(accounts.accounts().stream().allMatch(row -> row.get("account").toString().startsWith("**** ")));
        Long id=jdbc.queryForObject("SELECT id FROM payout_account WHERE method='BANK'",Long.class);
        String request="withdraw-request-0001";
        var first=accounts.withdraw(new BigDecimal("40"),id,request,"  本月服务收入  ");
        assertEquals("本月服务收入", first.getApplyRemark());
        assertEquals("本月服务收入", service.withdrawals(7L).get(0).getApplyRemark());
        assertEquals(first.getId(),accounts.withdraw(new BigDecimal("40"),id,request,"本月服务收入").getId());
        assertThrows(BizException.class, () -> accounts.withdraw(new BigDecimal("40"),id,request,"其他用途"));
        assertThrows(BizException.class, () -> accounts.withdraw(new BigDecimal("41"),id,request));
        assertThrows(BizException.class, () -> accounts.withdraw(BigDecimal.ONE,id,"withdraw-invalid-note-001","备".repeat(201)));
        assertEquals(1, service.withdrawals(7L).size());
        service.approveWithdraw(first.getId());
        service.approveWithdraw(first.getId());
        assertEquals("APPROVED",service.withdrawals(7L).get(0).getStatus());
        assertEquals(0,new BigDecimal("40").compareTo(service.myWallet(7L).getFrozenAmount()));
        verify(payout,never()).transfer(anyString(),anyLong(),any());
        service.rejectWithdraw(first.getId(),"请核对收款信息");
        service.rejectWithdraw(first.getId(),"重复请求");
        assertEquals(0,new BigDecimal("100").compareTo(service.myWallet(7L).getAvailableAmount()));
        identity(8L,3L,"WORKER");
        assertTrue(accounts.accounts().isEmpty());
        assertThrows(BizException.class, () -> accounts.withdraw(BigDecimal.ONE,id,"withdraw-request-0002"));
    }
    @Test void optionalWithdrawalRemarkSupportsLegacyRetriesAndAdminReview() {
        seedWallet();
        identity(7L, 3L, "WORKER");
        accounts.bind(new PayoutAccountService.AccountInput("ALIPAY", "张师傅", "18800003101", ""));
        Long accountId = jdbc.queryForObject("SELECT id FROM payout_account", Long.class);
        var first = accounts.withdraw(BigDecimal.TEN, accountId, "withdraw-legacy-note-001");
        jdbc.update("UPDATE withdraw_apply SET apply_remark=NULL WHERE id=?", first.getId());
        assertEquals(first.getId(), accounts.withdraw(BigDecimal.TEN, accountId, "withdraw-legacy-note-001", "  ").getId());
        var second = accounts.withdraw(BigDecimal.ONE, accountId, "withdraw-max-note-0001", "备".repeat(200));
        identity(10L, 3L, "ADMIN");
        assertTrue(service.pendingWithdraws().stream().anyMatch(row -> row.getId().equals(second.getId())
                && row.getApplyRemark().length() == 200));
        identity(10L, 4L, "ADMIN");
        assertTrue(service.pendingWithdraws().isEmpty());
    }
    @Test void tipCreditsFullAmountAndDuplicateEventIsIgnored() {
        seedWallet();
        service.creditTip("PAY12345",7L,new BigDecimal("5"));
        service.creditTip("PAY12345",7L,new BigDecimal("5"));
        service.creditTip("PAY12346",7L,new BigDecimal("2"));
        assertEquals(0,new BigDecimal("107").compareTo(service.myWallet(7L).getAvailableAmount()));
        assertEquals(0,new BigDecimal("7").compareTo(service.myWallet(7L).getTotalEarned()));
        assertEquals(2,service.ledgerList(7L).size());
        identity(7L,4L,"WORKER");
        assertTrue(service.ledgerList(7L).isEmpty());
    }
    @Test void concurrentBoundWithdrawalRetryFreezesOnlyOnce() throws Exception {
        seedWallet();
        identity(7L,3L,"WORKER");
        accounts.bind(new PayoutAccountService.AccountInput("ALIPAY","张师傅","18800003101",""));
        Long accountId=jdbc.queryForObject("SELECT id FROM payout_account",Long.class);
        ExecutorService executor=Executors.newFixedThreadPool(2);
        Callable<Long> request=() -> {
            identity(7L,3L,"WORKER");
            try { return accounts.withdraw(new BigDecimal("40"),accountId,"withdraw-concurrent-01").getId(); }
            finally { UserContext.clear(); }
        };
        try {
            var first=executor.submit(request); var second=executor.submit(request);
            assertEquals(first.get(15,TimeUnit.SECONDS),second.get(15,TimeUnit.SECONDS));
            assertEquals(1,service.withdrawals(7L).size());
            assertEquals(0,new BigDecimal("60").compareTo(service.myWallet(7L).getAvailableAmount()));
        } finally { executor.shutdownNow(); }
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
