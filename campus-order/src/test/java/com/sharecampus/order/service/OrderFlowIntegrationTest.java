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
    @Import({OrderService.class, AftercareService.class, MaintenanceService.class, MaintenanceSlaJob.class, MybatisPlusConfig.class})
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
    @Autowired AftercareService aftercare;
    @Autowired MaintenanceService maintenance;
    @Autowired MaintenanceSlaJob maintenanceSlaJob;
    @Autowired MaintenanceRequestMapper maintenanceRequests;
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
        java.util.concurrent.atomic.AtomicLong generatedId = new java.util.concurrent.atomic.AtomicLong(1000);
        when(ids.nextId()).thenAnswer(invocation -> generatedId.incrementAndGet());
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

    @Test void aftercareSupportsReworkConfirmationAndAppealWithHistory() {
        seed("COMPLETED");
        var row = aftercare.create("ORD-1", "REWORK", "修复后再次故障", "request-1234567890");
        assertEquals(row.getId(), aftercare.create("ORD-1", "REWORK", "修复后再次故障", "request-1234567890").getId());
        identity(10L, 3L, "ADMIN");
        aftercare.handle(row.getId(), "ACCEPT", "安排原师傅返修", 9L);
        identity(9L, 3L, "WORKER");
        aftercare.handle(row.getId(), "SUBMIT", "已更换配件并完成检查", null);
        identity(7L, 3L, "STUDENT");
        aftercare.handle(row.getId(), "CONFIRM", "已确认修复", null);
        aftercare.handle(row.getId(), "APPEAL", "仍有间歇故障", null);
        var detail = aftercare.detail(row.getId());
        assertEquals("APPEALED", ((AftercareCase) detail.get("case")).getStatus());
        assertEquals(5, ((List<?>) detail.get("logs")).size());
        assertEquals("COMPLETED", service.reviewInfo(1L, 7L).getStatus());
    }

    @Test void aftercareEnforcesStatusTenantOwnerAndRole() {
        seed("WAIT_CONFIRM");
        assertThrows(BizException.class, () -> aftercare.create("ORD-1", "COMPLAINT", "问题说明", "request-1234567890"));
        jdbc.update("UPDATE t_order SET status='COMPLETED'");
        var row = aftercare.create("ORD-1", "COMPLAINT", "问题说明", "request-1234567890");
        assertThrows(BizException.class, () -> aftercare.create("ORD-1", "REWORK", "重复申请", "request-9876543210"));
        assertThrows(BizException.class, () -> aftercare.handle(row.getId(), "ACCEPT", "越权受理", 9L));
        identity(8L, 3L, "STUDENT");
        assertTrue(aftercare.list(null, 1).isEmpty());
        assertThrows(BizException.class, () -> aftercare.detail(row.getId()));
        identity(7L, 4L, "ADMIN");
        assertTrue(aftercare.list(null, 1).isEmpty());
        assertThrows(BizException.class, () -> aftercare.handle(row.getId(), "REJECT", "跨学校操作", null));
    }

    @Test void complaintRejectionAllowsStudentAppealAndRecordsReason() {
        seed("COMPLETED");
        var row = aftercare.create("ORD-1", "COMPLAINT", "服务质量问题", "request-1234567890");
        identity(10L, 3L, "ADMIN");
        aftercare.handle(row.getId(), "REJECT", "请补充情况", null);
        identity(7L, 3L, "STUDENT");
        aftercare.handle(row.getId(), "APPEAL", "补充完整问题经过", null);
        assertEquals(1, aftercare.list("ORD-1", 1).get(0).getAppealCount());
    }

    @Test void completedOrderScanUsesCursorAndTenantBoundary() {
        seed("COMPLETED");
        assertEquals(1, service.completedOrders(0).size());
        assertTrue(service.completedOrders(1).isEmpty());
        identity(7L, 4L, "ADMIN");
        assertTrue(service.completedOrders(0).isEmpty());
        assertEquals(List.of(3L), service.completedTenants());
    }

    @Test void tenantOrderUsageCountsOnlyRequestedTenant() {
        seed("COMPLETED");
        jdbc.update("INSERT INTO t_order (order_id,tenant_id,order_no,user_id,spu_id,sku_id,status,actual_amount,create_time) VALUES (2,4,'OTHER-TODAY',8,1,2,'COMPLETED',12.50,CURRENT_TIMESTAMP)");
        jdbc.update("UPDATE t_order SET create_time=? WHERE order_id IN (1,2)", LocalDateTime.now());
        assertEquals(1L, service.todayOrderCount(3L));
        assertEquals(1L, service.todayOrderCount(4L));
    }

    @Test void simultaneousAftercareRequestsCreateOneActiveCase() throws Exception {
        seed("COMPLETED");
        var executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            var requests = new ArrayList<Future<Boolean>>();
            for (int index = 0; index < 2; index++) {
                String requestId = "parallel-request-" + index;
                requests.add(executor.submit(() -> {
                    identity(7L, 3L, "STUDENT");
                    try { start.await(); aftercare.create("ORD-1", "REWORK", "并发申请", requestId); return true; }
                    catch (BizException expected) { return false; }
                    finally { UserContext.clear(); }
                }));
            }
            start.countDown();
            assertNotEquals(requests.get(0).get(15, TimeUnit.SECONDS), requests.get(1).get(15, TimeUnit.SECONDS));
            assertEquals(1, aftercare.list("ORD-1", 1).size());
        } finally { executor.shutdownNow(); }
    }

    private void seedMaintenanceAssets() {
        jdbc.update("INSERT INTO maintenance_space(id,tenant_id,space_type,space_code,name,status) VALUES (101,3,'BUILDING','BLD-A','宿舍 A','ACTIVE')");
        jdbc.update("INSERT INTO campus_asset(id,tenant_id,space_id,asset_code,name,category,public_facility,status) VALUES (201,3,101,'PUB-1','公共热水器','热水设备',1,'ACTIVE')");
        jdbc.update("INSERT INTO campus_asset(id,tenant_id,space_id,asset_code,name,category,public_facility,status) VALUES (202,3,101,'ROOM-1','个人空调','空调',0,'ACTIVE')");
    }

    private com.sharecampus.order.entity.MaintenanceRequest createMaintenance(String requestId, Long assetId) {
        return maintenance.create(requestId, 101L, assetId, "设备故障", "设备无法正常运行", "NORMAL");
    }

    @Test void publicFacilityRepairIsSchoolFundedAndPrivateRepairUsesSimulatedPayment() {
        seedMaintenanceAssets();
        var publicRepair = createMaintenance("public-request-0001", 201L);
        assertEquals("SCHOOL", publicRepair.getPayer());
        assertEquals("NOT_REQUIRED", publicRepair.getPaymentStatus());
        assertEquals("OPEN", publicRepair.getStatus());

        var privateRepair = createMaintenance("private-request-0001", 202L);
        assertEquals("STUDENT", privateRepair.getPayer());
        assertEquals("PENDING_QUOTE", privateRepair.getStatus());
        identity(10L, 3L, "ADMIN");
        maintenance.quote(privateRepair.getId(), new BigDecimal("35.00"));
        assertEquals("PENDING_PAYMENT", maintenance.detail(privateRepair.getId()).get("request") instanceof com.sharecampus.order.entity.MaintenanceRequest r ? r.getStatus() : "");
        identity(7L, 3L, "STUDENT");
        maintenance.simulatePayment(privateRepair.getId());
        var paid = (com.sharecampus.order.entity.MaintenanceRequest) maintenance.detail(privateRepair.getId()).get("request");
        assertEquals("SIMULATED_PAID", paid.getPaymentStatus());
        assertEquals("OPEN", paid.getStatus());
    }

    @Test void maintenanceLifecycleRequiresAssignmentCheckinEvidenceAndStudentAcceptance() {
        seedMaintenanceAssets();
        var repair = createMaintenance("lifecycle-request-001", 201L);
        identity(10L, 3L, "ADMIN");
        maintenance.assign(repair.getId(), 9L);
        identity(9L, 3L, "WORKER");
        maintenance.accept(repair.getId());
        assertThrows(BizException.class, () -> maintenance.complete(repair.getId(), "done", "before.jpg", "after.jpg", 30));
        maintenance.checkin(repair.getId(), "到达现场", "checkin.jpg");
        maintenance.complete(repair.getId(), "更换完成", "before.jpg", "after.jpg", 30);
        identity(7L, 3L, "STUDENT");
        maintenance.confirm(repair.getId(), false, "仍有异常");
        assertEquals("REWORK", ((com.sharecampus.order.entity.MaintenanceRequest) maintenance.detail(repair.getId()).get("request")).getStatus());
        identity(10L, 3L, "ADMIN");
        maintenance.assign(repair.getId(), 9L);
        identity(9L, 3L, "WORKER");
        maintenance.accept(repair.getId());
        maintenance.checkin(repair.getId(), "二次到场", "checkin-2.jpg");
        maintenance.complete(repair.getId(), "复检完成", "before-2.jpg", "after-2.jpg", 15);
        identity(7L, 3L, "STUDENT");
        maintenance.confirm(repair.getId(), true, "验收通过");
        var detail = maintenance.detail(repair.getId());
        assertEquals("COMPLETED", ((com.sharecampus.order.entity.MaintenanceRequest) detail.get("request")).getStatus());
        assertEquals(11, ((List<?>) detail.get("logs")).size());
    }

    @Test void maintenanceEnforcesTenantOwnerAndRoleAndRequestIdempotency() {
        seedMaintenanceAssets();
        var repair = createMaintenance("idempotent-request-01", 201L);
        assertEquals(repair.getId(), createMaintenance("idempotent-request-01", 201L).getId());
        assertThrows(BizException.class, () -> maintenance.create("idempotent-request-01", 101L, 201L,
                "修改后的标题", "设备无法正常运行", "NORMAL"));
        identity(8L, 3L, "STUDENT");
        assertTrue(maintenance.list(null, 1).isEmpty());
        assertThrows(BizException.class, () -> maintenance.detail(repair.getId()));
        identity(7L, 4L, "STUDENT");
        assertTrue(maintenance.list(null, 1).isEmpty());
        identity(10L, 3L, "ADMIN");
        assertThrows(BizException.class, () -> maintenance.confirm(repair.getId(), true, "越权验收"));
    }

    @Test void maintenanceSlaPolicyCanBeConfiguredAndEscalatedIdempotently() {
        seedMaintenanceAssets();
        identity(10L, 3L, "ADMIN");
        assertEquals(4, maintenance.policies().size());
        var policy = new com.sharecampus.order.entity.MaintenanceSlaPolicy();
        policy.setPriority("NORMAL"); policy.setResponseMinutes(1); policy.setArrivalMinutes(2); policy.setResolutionMinutes(3);
        maintenance.savePolicy(policy);
        identity(7L, 3L, "STUDENT");
        var repair = createMaintenance("sla-request-0000001", 201L);
        jdbc.update("UPDATE maintenance_request SET response_due_at=?,arrival_due_at=?,resolution_due_at=? WHERE id=?",
                LocalDateTime.now().minusMinutes(4), LocalDateTime.now().minusMinutes(3), LocalDateTime.now().minusMinutes(2), repair.getId());
        identity(10L, 3L, "ADMIN");
        assertEquals(1, maintenance.escalate());
        assertEquals(0, maintenance.escalate());
        var updated = (com.sharecampus.order.entity.MaintenanceRequest) maintenance.detail(repair.getId()).get("request");
        assertEquals("BREACHED", updated.getSlaState());
        assertEquals(3, updated.getEscalationLevel());
    }

    @Test void maintenanceMaterialStockInAndWorkerConsumptionAreAuditedAndIdempotent() {
        seedMaintenanceAssets();
        var repair = createMaintenance("material-request-0001", 201L);
        identity(10L, 3L, "ADMIN");
        var material = maintenance.createMaterial("FUSE-10A", "10A 保险丝", "个");
        String stockOperation = "material-stock-operation-01";
        maintenance.restockMaterial(material.getId(), stockOperation, 3, "期初入库");
        maintenance.restockMaterial(material.getId(), stockOperation, 3, "期初入库");
        assertThrows(BizException.class, () -> maintenance.restockMaterial(material.getId(), stockOperation, 4, "重放参数不同"));

        maintenance.assign(repair.getId(), 9L);
        identity(9L, 3L, "WORKER");
        maintenance.accept(repair.getId());
        maintenance.checkin(repair.getId(), "到场", "checkin.jpg");
        String useOperation = "material-use-operation-01";
        maintenance.consumeMaterial(repair.getId(), useOperation, material.getId(), 2, "更换烧坏保险丝");
        maintenance.consumeMaterial(repair.getId(), useOperation, material.getId(), 2, "更换烧坏保险丝");

        assertEquals(1, maintenance.materials().get(0).getStockQuantity());
        assertEquals(1, ((List<?>) maintenance.detail(repair.getId()).get("materials")).size());
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM maintenance_material_log WHERE material_id=?", Integer.class, material.getId()));
        assertThrows(BizException.class, () -> maintenance.consumeMaterial(repair.getId(),
                "material-use-operation-02", material.getId(), 2, "超出余量"));
        assertEquals(1, maintenance.materials().get(0).getStockQuantity());
    }

    @Test void concurrentMaterialConsumptionCannotOversellLastUnit() throws Exception {
        seedMaintenanceAssets();
        var firstRepair = createMaintenance("material-race-request-01", 201L);
        var secondRepair = createMaintenance("material-race-request-02", 201L);
        identity(10L, 3L, "ADMIN");
        var material = maintenance.createMaterial("WASHER-M8", "M8 垫片", "个");
        maintenance.restockMaterial(material.getId(), "material-race-stock-01", 1, "入库");
        maintenance.assign(firstRepair.getId(), 9L);
        maintenance.assign(secondRepair.getId(), 9L);
        identity(9L, 3L, "WORKER");
        maintenance.accept(firstRepair.getId());
        maintenance.checkin(firstRepair.getId(), "到场", "one.jpg");
        maintenance.accept(secondRepair.getId());
        maintenance.checkin(secondRepair.getId(), "到场", "two.jpg");

        var start = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        try {
            var first = executor.submit(() -> consumeAtSameTime(start, firstRepair.getId(), material.getId(), "material-race-use-01"));
            var second = executor.submit(() -> consumeAtSameTime(start, secondRepair.getId(), material.getId(), "material-race-use-02"));
            start.countDown();
            assertNotEquals(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS));
        } finally {
            executor.shutdownNow();
        }
        assertEquals(0, jdbc.queryForObject("SELECT stock_quantity FROM maintenance_material WHERE id=?", Integer.class, material.getId()));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM maintenance_material_log WHERE material_id=? AND action='CONSUME'", Integer.class, material.getId()));
    }

    private boolean consumeAtSameTime(CountDownLatch start, Long requestId, Long materialId, String operationId) {
        identity(9L, 3L, "WORKER");
        try {
            start.await();
            maintenance.consumeMaterial(requestId, operationId, materialId, 1, "并发使用");
            return true;
        } catch (BizException rejected) {
            return false;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        } finally {
            UserContext.clear();
        }
    }

    @Test void maintenanceMaterialConsumptionRejectsUnassignedWorkerAndCrossTenantAccess() {
        seedMaintenanceAssets();
        var repair = createMaintenance("material-permission-request", 201L);
        identity(10L, 3L, "ADMIN");
        var material = maintenance.createMaterial("BOLT-M8", "M8 螺栓", "个");
        maintenance.restockMaterial(material.getId(), "material-stock-operation-02", 1, "入库");

        identity(11L, 3L, "WORKER");
        assertThrows(BizException.class, () -> maintenance.consumeMaterial(repair.getId(),
                "material-use-operation-03", material.getId(), 1, null));
        identity(10L, 4L, "ADMIN");
        assertTrue(maintenance.materials().isEmpty());
        assertThrows(BizException.class, () -> maintenance.materialHistory(material.getId(), 1));
        assertEquals(1, jdbc.queryForObject("SELECT stock_quantity FROM maintenance_material WHERE id=?", Integer.class, material.getId()));
    }

    @Test void materialOperationsRejectInvalidQuantitiesAndInactiveWorkOrders() {
        seedMaintenanceAssets();
        var repair = createMaintenance("material-boundary-request-01", 201L);
        assertThrows(BizException.class, () -> maintenance.createMaterial("ILLEGAL", "学生建档", "个"));
        identity(10L, 3L, "ADMIN");
        var material = maintenance.createMaterial("SEAL-01", "密封圈", "个");
        for (Integer quantity : Arrays.asList(null, 0, -1, 10001)) {
            assertThrows(BizException.class, () -> maintenance.restockMaterial(material.getId(),
                    "material-invalid-stock-01", quantity, null));
        }
        maintenance.restockMaterial(material.getId(), "material-boundary-stock-01", 1, null);
        maintenance.assign(repair.getId(), 9L);
        identity(9L, 3L, "WORKER");
        assertThrows(BizException.class, () -> maintenance.consumeMaterial(repair.getId(),
                "material-invalid-use-01", material.getId(), 1, null));
        assertEquals(1, maintenance.materials().get(0).getStockQuantity());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM maintenance_material_log WHERE action='CONSUME'", Integer.class));
    }

    private record MaterialRepair(Long requestId, Long materialId) {}

    private MaterialRepair prepareMaterialReturn() {
        seedMaintenanceAssets();
        var repair = createMaintenance("material-return-request-01", 201L);
        identity(10L, 3L, "ADMIN");
        var material = maintenance.createMaterial("RETURN-FUSE", "退料测试保险丝", "个");
        maintenance.restockMaterial(material.getId(), "return-stock-operation-01", 3, "入库");
        maintenance.assign(repair.getId(), 9L);
        identity(9L, 3L, "WORKER");
        maintenance.accept(repair.getId());
        maintenance.checkin(repair.getId(), "到场", "checkin.jpg");
        maintenance.consumeMaterial(repair.getId(), "return-consume-operation-01", material.getId(), 2, "领用");
        return new MaterialRepair(repair.getId(), material.getId());
    }

    @ParameterizedTest
    @ValueSource(strings = {"IN_PROGRESS", "WAIT_CONFIRM"})
    void materialReturnRestoresStockAndAuditsOnceAcrossRetries(String status) {
        var fixture = prepareMaterialReturn();
        jdbc.update("UPDATE maintenance_request SET status=? WHERE id=?", status, fixture.requestId());
        String operationId = "return-idempotent-operation-01";
        maintenance.returnMaterial(fixture.requestId(), operationId, fixture.materialId(), 1, "归还余料");
        maintenance.returnMaterial(fixture.requestId(), operationId, fixture.materialId(), 1, "归还余料");
        assertEquals(2, maintenance.materials().get(0).getStockQuantity());
        assertEquals(2, ((List<?>) maintenance.detail(fixture.requestId()).get("materials")).size());
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM maintenance_log WHERE action='MATERIAL_RETURN'", Integer.class));
        assertThrows(BizException.class, () -> maintenance.returnMaterial(fixture.requestId(), operationId,
                fixture.materialId(), 2, "归还余料"));
        assertThrows(BizException.class, () -> maintenance.returnMaterial(fixture.requestId(), operationId,
                fixture.materialId(), 1, "修改说明"));
        assertThrows(BizException.class, () -> maintenance.returnMaterial(fixture.requestId(), "return-consume-operation-01",
                fixture.materialId(), 2, "领用"));
        jdbc.update("UPDATE maintenance_request SET status='COMPLETED' WHERE id=?", fixture.requestId());
        maintenance.returnMaterial(fixture.requestId(), operationId, fixture.materialId(), 1, "归还余料");
        assertThrows(BizException.class, () -> maintenance.returnMaterial(fixture.requestId(), "return-completed-operation",
                fixture.materialId(), 1, null));
        identity(10L, 3L, "ADMIN");
        assertEquals(3, maintenance.materialHistory(fixture.materialId(), 1).size());
        assertEquals("RETURN", maintenance.materialHistory(fixture.materialId(), 1).get(0).getAction());
    }

    @Test void materialReturnRejectsExcessInvalidQuantityAndUnconsumedMaterial() {
        var fixture = prepareMaterialReturn();
        for (Integer quantity : Arrays.asList(null, 0, -1, 3, 10001)) {
            assertThrows(BizException.class, () -> maintenance.returnMaterial(fixture.requestId(),
                    "return-invalid-operation-01", fixture.materialId(), quantity, null));
        }
        assertThrows(BizException.class, () -> maintenance.returnMaterial(fixture.requestId(),
                "bad", fixture.materialId(), 1, null));
        assertThrows(BizException.class, () -> maintenance.returnMaterial(fixture.requestId(),
                "return-long-note-operation", fixture.materialId(), 1, "x".repeat(501)));
        identity(10L, 3L, "ADMIN");
        var unused = maintenance.createMaterial("UNUSED", "未领材料", "个");
        identity(9L, 3L, "WORKER");
        assertThrows(BizException.class, () -> maintenance.returnMaterial(fixture.requestId(),
                "return-unused-operation-01", unused.getId(), 1, null));
        maintenance.returnMaterial(fixture.requestId(), "return-all-operation-01", fixture.materialId(), 2, null);
        assertThrows(BizException.class, () -> maintenance.returnMaterial(fixture.requestId(),
                "return-over-operation-01", fixture.materialId(), 1, null));
        assertEquals(3, jdbc.queryForObject("SELECT stock_quantity FROM maintenance_material WHERE id=?", Integer.class, fixture.materialId()));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM maintenance_material_log WHERE action='RETURN'", Integer.class));
    }

    @Test void materialReturnEnforcesRoleAssignedWorkerAndTenantIncludingRetries() {
        var fixture = prepareMaterialReturn();
        String operationId = "return-permission-operation";
        maintenance.returnMaterial(fixture.requestId(), operationId, fixture.materialId(), 1, null);
        for (String role : List.of("STUDENT", "ADMIN")) {
            identity(9L, 3L, role);
            assertThrows(BizException.class, () -> maintenance.returnMaterial(fixture.requestId(), operationId, fixture.materialId(), 1, null));
        }
        identity(11L, 3L, "WORKER");
        assertThrows(BizException.class, () -> maintenance.returnMaterial(fixture.requestId(), operationId, fixture.materialId(), 1, null));
        identity(9L, 4L, "WORKER");
        assertThrows(BizException.class, () -> maintenance.returnMaterial(fixture.requestId(), operationId, fixture.materialId(), 1, null));
        assertThrows(BizException.class, () -> maintenance.detail(fixture.requestId()));
        assertEquals(2, jdbc.queryForObject("SELECT stock_quantity FROM maintenance_material WHERE id=?", Integer.class, fixture.materialId()));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM maintenance_material_log WHERE action='RETURN'", Integer.class));
    }

    @Test void materialReturnBalanceStaysWithinItsWorkOrderAndIncludesLaterConsumption() {
        var fixture = prepareMaterialReturn();
        identity(7L, 3L, "STUDENT");
        var second = createMaintenance("return-second-request-01", 201L);
        identity(10L, 3L, "ADMIN");
        maintenance.assign(second.getId(), 9L);
        identity(9L, 3L, "WORKER");
        maintenance.accept(second.getId());
        maintenance.checkin(second.getId(), "到场", "second.jpg");
        assertThrows(BizException.class, () -> maintenance.returnMaterial(second.getId(),
                "return-wrong-request-01", fixture.materialId(), 1, null));
        maintenance.returnMaterial(fixture.requestId(), "return-cycle-operation-01", fixture.materialId(), 2, null);
        maintenance.consumeMaterial(fixture.requestId(), "return-cycle-consume-01", fixture.materialId(), 1, null);
        assertThrows(BizException.class, () -> maintenance.returnMaterial(fixture.requestId(),
                "return-cycle-excess-01", fixture.materialId(), 2, null));
        maintenance.returnMaterial(fixture.requestId(), "return-cycle-operation-02", fixture.materialId(), 1, null);
        assertEquals(3, maintenance.materials().get(0).getStockQuantity());
        assertEquals(4, ((List<?>) maintenance.detail(fixture.requestId()).get("materials")).size());
    }

    @Test void materialReturnRejectsStockOverflowWithoutWritingAudit() {
        var fixture = prepareMaterialReturn();
        jdbc.update("UPDATE maintenance_material SET stock_quantity=? WHERE id=?", Integer.MAX_VALUE, fixture.materialId());
        assertThrows(BizException.class, () -> maintenance.returnMaterial(fixture.requestId(),
                "return-overflow-operation", fixture.materialId(), 1, null));
        assertEquals(Integer.MAX_VALUE, maintenance.materials().get(0).getStockQuantity());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM maintenance_material_log WHERE action='RETURN'", Integer.class));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM maintenance_log WHERE action='MATERIAL_RETURN'", Integer.class));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void concurrentMaterialReturnsPreserveBalanceAndIdempotency(boolean sameOperation) throws Exception {
        var fixture = prepareMaterialReturn();
        var start = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        Callable<Boolean> firstOperation = () -> returnAtSameTime(start, fixture, "return-concurrent-operation-01");
        Callable<Boolean> secondOperation = () -> returnAtSameTime(start, fixture,
                sameOperation ? "return-concurrent-operation-01" : "return-concurrent-operation-02");
        try {
            var first = executor.submit(firstOperation);
            var second = executor.submit(secondOperation);
            start.countDown();
            boolean firstResult = first.get(15, TimeUnit.SECONDS);
            boolean secondResult = second.get(15, TimeUnit.SECONDS);
            if (sameOperation) assertTrue(firstResult && secondResult);
            else assertNotEquals(firstResult, secondResult);
        } finally {
            executor.shutdownNow();
        }
        assertEquals(3, maintenance.materials().get(0).getStockQuantity());
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM maintenance_material_log WHERE action='RETURN'", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM maintenance_log WHERE action='MATERIAL_RETURN'", Integer.class));
    }

    private boolean returnAtSameTime(CountDownLatch start, MaterialRepair fixture, String operationId) throws InterruptedException {
        identity(9L, 3L, "WORKER");
        try {
            start.await();
            maintenance.returnMaterial(fixture.requestId(), operationId, fixture.materialId(), 2, null);
            return true;
        } catch (BizException rejected) {
            return false;
        } finally {
            UserContext.clear();
        }
    }

    @Test void scheduledMaintenanceSlaScanEscalatesOnceWithSystemAuditActor() {
        seedMaintenanceAssets();
        var repair = createMaintenance("scheduled-sla-request-01", 201L);
        jdbc.update("UPDATE maintenance_request SET response_due_at=?,arrival_due_at=?,resolution_due_at=? WHERE id=?",
                LocalDateTime.now().minusMinutes(4), LocalDateTime.now().minusMinutes(3), LocalDateTime.now().minusMinutes(2), repair.getId());

        maintenanceSlaJob.scanOverdueRequests();
        maintenanceSlaJob.scanOverdueRequests();

        var updated = (com.sharecampus.order.entity.MaintenanceRequest) maintenance.detail(repair.getId()).get("request");
        assertEquals("BREACHED", updated.getSlaState());
        assertEquals(3, updated.getEscalationLevel());
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM maintenance_log WHERE request_id=? AND action='SLA_ESCALATE'", Integer.class, repair.getId()));
        assertEquals(0L, jdbc.queryForObject("SELECT actor_id FROM maintenance_log WHERE request_id=? AND action='SLA_ESCALATE'", Long.class, repair.getId()));
        verify(sender, times(1)).send(eq("notify.exchange"), eq("notify.inbox"), argThat(message ->
                "maintenance.sla".equals(message.getType()) && message.getData().endsWith(":7")));
        assertTrue(maintenanceRequests.overdueSlaAcrossTenants(LocalDateTime.now()).isEmpty());
    }

    @Test void assetMaintenanceHistoryIsSchoolAdminOnlyAndTenantScoped() {
        seedMaintenanceAssets();
        var repair = createMaintenance("asset-history-request-01", 201L);
        identity(10L, 3L, "ADMIN");
        assertEquals(List.of(repair.getId()), maintenance.assetHistory(201L).stream().map(com.sharecampus.order.entity.MaintenanceRequest::getId).toList());
        identity(10L, 4L, "ADMIN");
        assertThrows(BizException.class, () -> maintenance.assetHistory(201L));
        identity(7L, 3L, "STUDENT");
        assertThrows(BizException.class, () -> maintenance.assetHistory(201L));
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
