package com.sharecampus.order.service;
import com.sharecampus.order.entity.*;
import com.sharecampus.order.entity.Order;
import com.sharecampus.order.mapper.*;
import com.sharecampus.order.feign.UserOrderClient;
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
import java.time.LocalDate;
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
    @Import({OrderService.class, AftercareService.class, MaintenanceService.class, MaintenanceSchedulingService.class, MaintenanceInspectionService.class, MaintenanceInspectionJob.class, MaintenanceProcurementService.class, MaintenanceSlaJob.class, MaintenancePaymentReminderJob.class, MybatisPlusConfig.class})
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
        @Bean SupplierPayoutChannel payoutChannel() { return new MockSupplierPayoutChannel(); }
    }
    @Autowired OrderService service;
    @Autowired AftercareService aftercare;
    @Autowired MaintenanceService maintenance;
    @Autowired MaintenanceSchedulingService scheduling;
    @Autowired MaintenanceInspectionService inspections;
    @Autowired MaintenanceInspectionJob maintenanceInspectionJob;
    @Autowired UserOrderClient userOrderClient;
    @Autowired MaintenanceProcurementService procurement;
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

    private void assignMaintenanceForTest(Long requestId, Long workerId) {
        identity(10L, 3L, "ADMIN");
        when(userOrderClient.workerEligible(workerId)).thenReturn(Result.success());
        if (jdbc.queryForObject("SELECT COUNT(*) FROM maintenance_worker_profile WHERE worker_id=?", Integer.class, workerId) == 0)
            jdbc.update("INSERT INTO maintenance_worker_profile(id,tenant_id,worker_id) VALUES(9000001,3,?)", workerId);
        if (jdbc.queryForObject("SELECT COUNT(*) FROM maintenance_worker_schedule WHERE worker_id=?", Integer.class, workerId) == 0)
            for (int day = 1; day <= 7; day++)
                jdbc.update("INSERT INTO maintenance_worker_schedule(id,tenant_id,worker_id,day_of_week,start_time,end_time,valid_from,valid_until) VALUES(?,?,?,?,?,?,?,?)",
                        9000010L + day, 3L, workerId, day, java.sql.Time.valueOf("00:00:00"), java.sql.Time.valueOf("23:59:00"),
                        LocalDate.now(), LocalDate.now().plusYears(1));
        Long spaceId = jdbc.queryForObject("SELECT space_id FROM maintenance_request WHERE id=?", Long.class, requestId);
        if (jdbc.queryForObject("SELECT COUNT(*) FROM maintenance_worker_area WHERE worker_id=? AND space_id=?", Integer.class, workerId, spaceId) == 0)
            jdbc.update("INSERT INTO maintenance_worker_area(id,tenant_id,worker_id,space_id) VALUES(?,?,?,?)",
                    9100000L + spaceId, 3L, workerId, spaceId);
        int activeCount = jdbc.queryForObject("SELECT COUNT(*) FROM maintenance_request WHERE worker_id=? AND status IN ('ASSIGNED','ACCEPTED','IN_PROGRESS','REWORK') AND scheduled_start_at IS NOT NULL", Integer.class, workerId);
        LocalDate day = LocalDate.now().plusDays(10 + activeCount / 6);
        LocalDateTime startsAt = day.atTime(1 + activeCount % 6 * 3, 0);
        maintenance.assignScheduled(requestId, workerId, startsAt, 60, null);
    }

    @Test void maintenanceSchedulingValidatesWorkerProfileAndLeave() {
        seedMaintenanceAssets();
        identity(9L, 3L, "WORKER");
        when(userOrderClient.workerEligible(9L)).thenReturn(Result.success());
        var today = LocalDate.now(java.time.ZoneId.of("Asia/Shanghai"));
        var slots = java.util.stream.IntStream.rangeClosed(1, 7).mapToObj(day ->
                new MaintenanceSchedulingService.ScheduleInput(day, java.time.LocalTime.of(8, 0),
                        java.time.LocalTime.of(18, 0), today, today.plusMonths(6))).toList();
        scheduling.saveMySchedules(slots);
        scheduling.requestMySkills(List.of("ELECTRICAL"));
        var detail = scheduling.myDetails();
        assertEquals(7, detail.schedules().size());
        assertEquals("PENDING", detail.skills().get(0).getStatus());
        identity(10L, 3L, "ADMIN");
        var skill = scheduling.decideSkill(detail.skills().get(0).getId(), true, "证书已核验");
        assertEquals("VERIFIED", skill.getStatus());
        identity(9L, 3L, "WORKER");
        var leave = scheduling.requestMyLeave(new MaintenanceSchedulingService.LeaveInput(
                today.plusDays(14).atTime(10, 0), today.plusDays(14).atTime(12, 0), "个人事务"));
        identity(10L, 3L, "ADMIN");
        leave = scheduling.decideLeave(leave.getId(), new MaintenanceSchedulingService.LeaveDecisionInput(true, "已安排替班"));
        assertEquals("APPROVED", leave.getStatus());
        identity(9L, 3L, "WORKER");
        assertThrows(BizException.class, () -> scheduling.saveMySchedules(List.of(
                new MaintenanceSchedulingService.ScheduleInput(1, java.time.LocalTime.of(9, 0), java.time.LocalTime.of(12, 0), today, today.plusMonths(6)),
                new MaintenanceSchedulingService.ScheduleInput(1, java.time.LocalTime.of(11, 0), java.time.LocalTime.of(13, 0), today, today.plusMonths(6)))));
    }

    @Test void inspectionPlanCreatesDailyTasksAndMaintenanceRemindersIdempotently() {
        seedMaintenanceAssets();
        LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Shanghai"));
        identity(10L, 3L, "ADMIN");
        var plan = inspections.savePlan(new MaintenanceInspectionService.PlanInput(null, 201L, 9L, "热水器月检", 7,
                today, "外观完好\n运行正常", 90, today.plusDays(20), true));

        maintenanceInspectionJob.scanDuePlans();
        maintenanceInspectionJob.scanDuePlans();
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM maintenance_inspection_task WHERE plan_id=?", Integer.class, plan.getId()));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM maintenance_reminder WHERE plan_id=?", Integer.class, plan.getId()));

        identity(9L, 3L, "WORKER");
        var task = inspections.myTasks().get(0).task();
        var input = new MaintenanceInspectionService.SubmitInput(List.of(
                new MaintenanceInspectionService.CheckAnswer("外观完好", true, ""),
                new MaintenanceInspectionService.CheckAnswer("运行正常", false, "运行噪声异常")), "现场复核发现问题");
        var completed = inspections.submit(task.getId(), input);
        assertEquals("ABNORMAL", completed.getStatus());
        assertNotNull(completed.getMaintenanceRequestId());
        assertEquals(completed.getId(), inspections.submit(task.getId(), input).getId());
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM maintenance_request WHERE request_id=?", Integer.class, "INSP-" + task.getId()));

        identity(10L, 3L, "ADMIN");
        var reminder = inspections.reminders(true).get(0);
        var ack = new MaintenanceInspectionService.ReminderDecision(today, "已完成保养");
        assertEquals("ACKNOWLEDGED", inspections.acknowledge(reminder.getId(), ack).getStatus());
        assertEquals(today.plusDays(90), jdbc.queryForObject("SELECT next_maintenance_on FROM maintenance_inspection_plan WHERE id=?", LocalDate.class, plan.getId()));
        assertTrue(inspections.reminders(true).isEmpty());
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
        assignMaintenanceForTest(repair.getId(), 9L);
        identity(9L, 3L, "WORKER");
        maintenance.accept(repair.getId());
        assertThrows(BizException.class, () -> maintenance.complete(repair.getId(), "done", "before.jpg", "after.jpg", 30));
        maintenance.checkin(repair.getId(), "到达现场", "checkin.jpg");
        maintenance.complete(repair.getId(), "更换完成", "before.jpg", "after.jpg", 30);
        identity(7L, 3L, "STUDENT");
        maintenance.confirm(repair.getId(), false, "仍有异常");
        assertEquals("REWORK", ((com.sharecampus.order.entity.MaintenanceRequest) maintenance.detail(repair.getId()).get("request")).getStatus());
        identity(10L, 3L, "ADMIN");
        assignMaintenanceForTest(repair.getId(), 9L);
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

    @Test void maintenanceFeedbackUsesSharedIdentityAndEnforcesOwnerAndTenant() {
        seedMaintenanceAssets();
        var repair = createMaintenance("feedback-request-001", 201L);
        jdbc.update("UPDATE maintenance_request SET worker_id=9,status='COMPLETED' WHERE id=?", repair.getId());
        var feedback = service.reviewInfo(repair.getId(), 7L);
        assertEquals(repair.getId(), feedback.getOrderId());
        assertEquals(repair.getRequestNo(), feedback.getOrderNo());
        assertEquals(9L, feedback.getWorkerId());
        assertEquals("COMPLETED", feedback.getStatus());
        identity(8L, 3L, "STUDENT");
        assertThrows(BizException.class, () -> service.reviewInfo(repair.getId(), 8L));
        identity(7L, 4L, "STUDENT");
        assertThrows(BizException.class, () -> service.reviewInfo(repair.getId(), 7L));
        identity(7L, 3L, "STUDENT");
        seed("COMPLETED");
        assertEquals("ORD-1", service.reviewInfo(1L, 7L).getOrderNo());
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

        assignMaintenanceForTest(repair.getId(), 9L);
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

    @Test void maintenanceMaterialCostUsesWeightedAverageAndSnapshotsWorkOrderCosts() {
        seedMaintenanceAssets();
        var repair = createMaintenance("material-cost-request-01", 201L);
        identity(10L, 3L, "ADMIN");
        var material = maintenance.createMaterial("COST-FUSE", "成本测试保险丝", "个");
        maintenance.restockMaterial(material.getId(), "material-cost-stock-01", 2, "期初补库", new BigDecimal("2.00"));
        var supplier = procurement.saveSupplier(null, new MaintenanceProcurementService.SupplierInput(
                "COST-SUP", "成本供应商", "联系人", "13800138000", null, "ACTIVE"));
        var purchase = procurement.create(new MaintenanceProcurementService.PurchaseInput("material-cost-purchase-01",
                supplier.getId(), null, List.of(new MaintenanceProcurementService.PurchaseLine(
                material.getId(), 2, new BigDecimal("4.00")))));
        procurement.receive(purchase.getId());

        var cost = maintenance.materialCost(material.getId());
        assertEquals(0, new BigDecimal("3.0000").compareTo(cost.averageUnitCost()));
        assertEquals(0, new BigDecimal("12.00").compareTo(cost.stockValue()));
        identity(7L, 3L, "STUDENT");
        assertThrows(BizException.class, () -> maintenance.materialCost(material.getId()));

        identity(10L, 3L, "ADMIN");
        assignMaintenanceForTest(repair.getId(), 9L);
        identity(9L, 3L, "WORKER");
        maintenance.accept(repair.getId());
        maintenance.checkin(repair.getId(), "到场", "cost.jpg");
        maintenance.consumeMaterial(repair.getId(), "material-cost-use-0001", material.getId(), 1, "维修领用");
        maintenance.returnMaterial(repair.getId(), "material-cost-return-01", material.getId(), 1, "余料退回");

        assertEquals(0, new BigDecimal("3.0000").compareTo(jdbc.queryForObject(
                "SELECT unit_cost FROM maintenance_material_log WHERE operation_id=?", BigDecimal.class, "material-cost-use-0001")));
        assertEquals(0, new BigDecimal("3.00").compareTo(jdbc.queryForObject(
                "SELECT total_cost FROM maintenance_material_log WHERE operation_id=?", BigDecimal.class, "material-cost-use-0001")));
        assertEquals(0, new BigDecimal("3.0000").compareTo(jdbc.queryForObject(
                "SELECT unit_cost FROM maintenance_material_log WHERE operation_id=?", BigDecimal.class, "material-cost-return-01")));
        assertEquals(4, maintenance.materials().get(0).getStockQuantity());
        identity(10L, 3L, "ADMIN");
        assertEquals(0, new BigDecimal("3.0000").compareTo(maintenance.materialCost(material.getId()).averageUnitCost()));
    }

    @Test void procurementContractsAreTenantScopedAndSnapshottedOnReceipt() {
        identity(10L, 3L, "ADMIN");
        LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Shanghai"));
        var material = maintenance.createMaterial("CONTRACT-FUSE", "合同测试材料", "个");
        var supplier = procurement.saveSupplier(null, new MaintenanceProcurementService.SupplierInput(
                "CONTRACT-SUP", "合同供应商", "联系人", "13800138000", null, "ACTIVE"));
        var contract = procurement.saveContract(null, new MaintenanceProcurementService.ContractInput(
                supplier.getId(), "CTR-2026-01", "维修材料年度合同", today.minusDays(1),
                today.plusDays(30), 15, "验收入库后 15 天结算", "ACTIVE"));
        var input = new MaintenanceProcurementService.PurchaseInput("contract-purchase-0001", supplier.getId(),
                "合同采购", List.of(new MaintenanceProcurementService.PurchaseLine(material.getId(), 2, new BigDecimal("5.00"))), contract.getId());
        var purchase = procurement.create(input);
        assertEquals(contract.getId(), purchase.getContractId());
        assertEquals("CTR-2026-01", purchase.getContractNo());
        procurement.receive(purchase.getId());
        var received = procurement.detail(purchase.getId()).purchase();
        assertEquals(today.plusDays(15), received.getPaymentDueOn());
        assertThrows(BizException.class, () -> procurement.saveContract(null, new MaintenanceProcurementService.ContractInput(
                supplier.getId(), "CTR-2026-02", "无效合同", today.plusDays(2), today.plusDays(1),
                0, "日期错误", "ACTIVE")));
        identity(10L, 4L, "ADMIN");
        assertTrue(procurement.contracts(null, 1).getRecords().isEmpty());
        assertThrows(BizException.class, () -> procurement.detail(purchase.getId()));
    }

    @Test void concurrentMaterialConsumptionCannotOversellLastUnit() throws Exception {
        seedMaintenanceAssets();
        var firstRepair = createMaintenance("material-race-request-01", 201L);
        var secondRepair = createMaintenance("material-race-request-02", 201L);
        identity(10L, 3L, "ADMIN");
        var material = maintenance.createMaterial("WASHER-M8", "M8 垫片", "个");
        maintenance.restockMaterial(material.getId(), "material-race-stock-01", 1, "入库");
        assignMaintenanceForTest(firstRepair.getId(), 9L);
        assignMaintenanceForTest(secondRepair.getId(), 9L);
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
        assignMaintenanceForTest(repair.getId(), 9L);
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
        assignMaintenanceForTest(repair.getId(), 9L);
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
        assignMaintenanceForTest(second.getId(), 9L);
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

    @Test void procurementSupplierPurchaseReceiveIsIdempotentAndRestocksAllLines() {
        identity(10L, 3L, "ADMIN");
        var firstMaterial = maintenance.createMaterial("PROC-FUSE", "采购保险丝", "个");
        var secondMaterial = maintenance.createMaterial("PROC-TAPE", "绝缘胶带", "卷");
        var supplier = procurement.saveSupplier(null, new MaintenanceProcurementService.SupplierInput(
                "SUP-001", "校园维修供应商", "张师傅", "13800138000", "电气材料", "ACTIVE"));
        var input = new MaintenanceProcurementService.PurchaseInput("purchase-request-00001", supplier.getId(), "首批备货", List.of(
                new MaintenanceProcurementService.PurchaseLine(firstMaterial.getId(), 3, new BigDecimal("2.50")),
                new MaintenanceProcurementService.PurchaseLine(secondMaterial.getId(), 2, new BigDecimal("8.00"))));
        var purchase = procurement.create(input);
        assertEquals(new BigDecimal("23.50"), purchase.getTotalAmount());
        assertEquals(purchase.getId(), procurement.create(input).getId());
        procurement.receive(purchase.getId());
        procurement.receive(purchase.getId());
        assertEquals(3, jdbc.queryForObject("SELECT stock_quantity FROM maintenance_material WHERE id=?", Integer.class, firstMaterial.getId()));
        assertEquals(2, jdbc.queryForObject("SELECT stock_quantity FROM maintenance_material WHERE id=?", Integer.class, secondMaterial.getId()));
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM maintenance_material_log WHERE action='STOCK_IN'", Integer.class));
        assertEquals("RECEIVED", procurement.detail(purchase.getId()).purchase().getStatus());
        assertThrows(BizException.class, () -> procurement.cancel(purchase.getId(), "不应取消已入库单"));
    }

    @Test void procurementRejectsInvalidLinesDuplicateMaterialsAndInactiveSuppliers() {
        identity(10L, 3L, "ADMIN");
        var material = maintenance.createMaterial("PROC-BOUNDARY", "采购边界材料", "个");
        var supplier = procurement.saveSupplier(null, new MaintenanceProcurementService.SupplierInput(
                "SUP-BOUNDARY", "边界供应商", "李师傅", "010-12345678", null, "ACTIVE"));
        assertThrows(BizException.class, () -> procurement.create(new MaintenanceProcurementService.PurchaseInput(
                "purchase-invalid-0001", supplier.getId(), null, List.of(
                new MaintenanceProcurementService.PurchaseLine(material.getId(), 1, new BigDecimal("1.001"))))));
        assertThrows(BizException.class, () -> procurement.create(new MaintenanceProcurementService.PurchaseInput(
                "purchase-invalid-0002", supplier.getId(), null, List.of(
                new MaintenanceProcurementService.PurchaseLine(material.getId(), 1, BigDecimal.ONE),
                new MaintenanceProcurementService.PurchaseLine(material.getId(), 2, BigDecimal.ONE)))));
        procurement.saveSupplier(supplier.getId(), new MaintenanceProcurementService.SupplierInput(
                "SUP-BOUNDARY", "边界供应商", "李师傅", "010-12345678", null, "DISABLED"));
        assertThrows(BizException.class, () -> procurement.create(new MaintenanceProcurementService.PurchaseInput(
                "purchase-inactive-0001", supplier.getId(), null, List.of(
                new MaintenanceProcurementService.PurchaseLine(material.getId(), 1, BigDecimal.ONE)))));
        assertThrows(BizException.class, () -> procurement.saveSupplier(null, new MaintenanceProcurementService.SupplierInput(
                "SUP-BOUNDARY", "重复供应商", "李师傅", "010-12345678", null, "ACTIVE")));
    }

    private record ProcurementFixture(Long supplierId, Long firstMaterialId, Long secondMaterialId,
                                      MaintenanceProcurementService.PurchaseInput input, Long purchaseId) {}

    private ProcurementFixture preparePurchase() {
        identity(10L, 3L, "ADMIN");
        var supplier = procurement.saveSupplier(null, new MaintenanceProcurementService.SupplierInput(
                "SUP-FIXTURE", "材料供应商", "联系人", "13800138000", "维修配件", "ACTIVE"));
        var first = maintenance.createMaterial("PROC-FIRST", "第一种材料", "个");
        var second = maintenance.createMaterial("PROC-SECOND", "第二种材料", "个");
        var input = new MaintenanceProcurementService.PurchaseInput("purchase-fixture-request", supplier.getId(), "采购测试", List.of(
                new MaintenanceProcurementService.PurchaseLine(first.getId(), 3, new BigDecimal("2.50")),
                new MaintenanceProcurementService.PurchaseLine(second.getId(), 2, new BigDecimal("8.00"))));
        return new ProcurementFixture(supplier.getId(), first.getId(), second.getId(), input, procurement.create(input).getId());
    }

    private MaintenanceProcurementService.ReceiptInput receiptInput(String requestId, String note,
            MaintenanceProcurementService.ReceiptLine... lines) {
        return new MaintenanceProcurementService.ReceiptInput(requestId, note, List.of(lines));
    }

    private MaintenanceQuote createQuote(ProcurementFixture fixture, String number, String price,
                                         int minimum, int leadDays, LocalDate from, LocalDate until) {
        return procurement.createQuote(new MaintenanceProcurementService.QuoteInput(fixture.supplierId(),
                fixture.firstMaterialId(), number, new BigDecimal(price), minimum, leadDays, from, until, "含税到校价"));
    }

    @Test void partialReceiptsRecordRejectionsReplaceDeliveriesAndStartTermsOnlyWhenComplete() {
        var fixture = preparePurchase();
        var today = LocalDate.now(java.time.ZoneId.of("Asia/Shanghai"));
        var contract = procurement.saveContract(null, new MaintenanceProcurementService.ContractInput(
                fixture.supplierId(), "RECEIPT-TERMS", "验收账期", today, today.plusYears(1), 15, "验收后结算", "ACTIVE"));
        var purchase = procurement.create(new MaintenanceProcurementService.PurchaseInput("partial-receipt-purchase",
                fixture.supplierId(), "分批送达", fixture.input().lines(), contract.getId(), today));
        var detail = procurement.detail(purchase.getId());
        var first = detail.items().get(0);
        var second = detail.items().get(1);
        var batch = receiptInput("partial-receipt-first", "一件破损退回", new MaintenanceProcurementService.ReceiptLine(first.getId(), 1, 1));
        procurement.receiveLines(purchase.getId(), batch);
        procurement.receiveLines(purchase.getId(), batch);
        detail = procurement.detail(purchase.getId());
        assertEquals("PARTIAL", detail.purchase().getStatus());
        assertNull(detail.purchase().getPaymentDueOn());
        assertNull(detail.purchase().getReceivedAt());
        assertEquals(1, detail.receipts().size());
        assertEquals(1, detail.items().get(0).getReceivedQuantity());
        assertEquals(1, detail.items().get(0).getRejectedQuantity());
        assertEquals(1, jdbc.queryForObject("SELECT stock_quantity FROM maintenance_material WHERE id=?", Integer.class, first.getMaterialId()));
        assertEquals(new BigDecimal("2.5000"), jdbc.queryForObject("SELECT average_unit_cost FROM maintenance_material WHERE id=?", BigDecimal.class, first.getMaterialId()));
        assertThrows(BizException.class, () -> procurement.cancel(purchase.getId(), "已有到货"));
        assertThrows(BizException.class, () -> procurement.recordPayment(purchase.getId(),
                new MaintenanceProcurementService.PaymentInput("partial-payment-request", BigDecimal.ONE, "REF", null)));
        procurement.receiveLines(purchase.getId(), receiptInput("partial-receipt-final", "补送合格", new MaintenanceProcurementService.ReceiptLine(first.getId(), 2, 0),
                new MaintenanceProcurementService.ReceiptLine(second.getId(), 2, 0)));
        procurement.receiveLines(purchase.getId(), batch);
        detail = procurement.detail(purchase.getId());
        assertEquals("RECEIVED", detail.purchase().getStatus());
        assertEquals(today.plusDays(15), detail.purchase().getPaymentDueOn());
        assertEquals(2, detail.receipts().size());
        assertEquals(3, detail.receiptLines().size());
        assertEquals(3, detail.items().get(0).getReceivedQuantity());
        assertEquals(1, detail.items().get(0).getRejectedQuantity());
        assertEquals(3, jdbc.queryForObject("SELECT stock_quantity FROM maintenance_material WHERE id=?", Integer.class, first.getMaterialId()));
        assertEquals(1, procurement.performance(fixture.supplierId()).summary().getOnTimeCount());
    }

    @Test void allRejectedBatchesAndFullRemainingReceiptPreserveStockAndLegacyShortIds() {
        var fixture = preparePurchase();
        var first = procurement.detail(fixture.purchaseId()).items().get(0);
        for (int index = 0; index < 2; index++) procurement.receiveLines(fixture.purchaseId(),
                receiptInput("rejected-batch-request-" + index, "整批退回", new MaintenanceProcurementService.ReceiptLine(first.getId(), 0, 3)));
        assertEquals(0, jdbc.queryForObject("SELECT stock_quantity FROM maintenance_material WHERE id=?", Integer.class, first.getMaterialId()));
        assertEquals(6, procurement.detail(fixture.purchaseId()).items().get(0).getRejectedQuantity());
        procurement.receive(fixture.purchaseId());
        procurement.receive(fixture.purchaseId());
        assertEquals(3, procurement.detail(fixture.purchaseId()).receipts().size());
        assertEquals(3, jdbc.queryForObject("SELECT stock_quantity FROM maintenance_material WHERE id=?", Integer.class, first.getMaterialId()));
        var other = procurement.create(new MaintenanceProcurementService.PurchaseInput("legacy-short-id-request",
                fixture.supplierId(), null, fixture.input().lines()));
        jdbc.update("UPDATE maintenance_purchase_item SET purchase_id=1 WHERE purchase_id=?", other.getId());
        jdbc.update("UPDATE maintenance_purchase SET id=1 WHERE id=?", other.getId());
        assertEquals("RECEIVED", procurement.receive(1L).getStatus());
    }

    @Test void receiptValidationRejectsOverdeliveryForeignDuplicatesAndChangedRetries() {
        var fixture = preparePurchase();
        var item = procurement.detail(fixture.purchaseId()).items().get(0);
        var valid = new MaintenanceProcurementService.ReceiptLine(item.getId(), 1, 0);
        assertThrows(BizException.class, () -> procurement.receiveLines(fixture.purchaseId(), null));
        for (var line : List.of(new MaintenanceProcurementService.ReceiptLine(item.getId(), -1, 0),
                new MaintenanceProcurementService.ReceiptLine(item.getId(), 0, 0),
                new MaintenanceProcurementService.ReceiptLine(item.getId(), 2, 2),
                new MaintenanceProcurementService.ReceiptLine(item.getId(), null, 0),
                new MaintenanceProcurementService.ReceiptLine(99999L, 1, 0))) {
            assertThrows(BizException.class, () -> procurement.receiveLines(fixture.purchaseId(), receiptInput("invalid-receipt-request", null, line)));
        }
        assertThrows(BizException.class, () -> procurement.receiveLines(fixture.purchaseId(), receiptInput("duplicate-receipt-request", null, valid, valid)));
        assertThrows(BizException.class, () -> procurement.receiveLines(fixture.purchaseId(), receiptInput("rejected-receipt-request", " ",
                new MaintenanceProcurementService.ReceiptLine(item.getId(), 0, 1))));
        var original = receiptInput("valid-receipt-request", null, valid);
        procurement.receiveLines(fixture.purchaseId(), original);
        assertThrows(BizException.class, () -> procurement.receiveLines(fixture.purchaseId(), receiptInput(original.requestId(), "变更说明", valid)));
        assertThrows(BizException.class, () -> procurement.receiveLines(fixture.purchaseId(), receiptInput(original.requestId(), null,
                new MaintenanceProcurementService.ReceiptLine(item.getId(), 2, 0))));
        identity(11L, 3L, "ADMIN");
        assertThrows(BizException.class, () -> procurement.receiveLines(fixture.purchaseId(), original));
        identity(10L, 3L, "ADMIN");
        assertEquals(1, procurement.detail(fixture.purchaseId()).receipts().size());
    }

    @Test void partialReceiptFailureRollsBackBatchCountersStockAndCosts() {
        var fixture = preparePurchase();
        var items = procurement.detail(fixture.purchaseId()).items();
        jdbc.update("UPDATE maintenance_material SET stock_quantity=? WHERE id=?", Integer.MAX_VALUE, fixture.secondMaterialId());
        var input = receiptInput("rollback-receipt-request", null,
                new MaintenanceProcurementService.ReceiptLine(items.get(0).getId(), 1, 0),
                new MaintenanceProcurementService.ReceiptLine(items.get(1).getId(), 1, 0));
        assertThrows(BizException.class, () -> procurement.receiveLines(fixture.purchaseId(), input));
        assertEquals(0, procurement.detail(fixture.purchaseId()).receipts().size());
        assertEquals(0, procurement.detail(fixture.purchaseId()).items().get(0).getReceivedQuantity());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM maintenance_material_log", Integer.class));
        assertEquals(0, jdbc.queryForObject("SELECT stock_quantity FROM maintenance_material WHERE id=?", Integer.class, fixture.firstMaterialId()));
        jdbc.update("UPDATE maintenance_material SET stock_quantity=0 WHERE id=?", fixture.secondMaterialId());
        assertEquals("PARTIAL", procurement.receiveLines(fixture.purchaseId(), input).getStatus());
    }

    @ParameterizedTest @ValueSource(booleans = {false, true})
    void concurrentReceiptBatchesSerializeDuplicatesAndOverdelivery(boolean sameRequest) throws Exception {
        var fixture = preparePurchase();
        var itemId = procurement.detail(fixture.purchaseId()).items().get(0).getId();
        var executor = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var futures = new ArrayList<Future<Boolean>>();
            for (int index = 0; index < 2; index++) {
                String request = "concurrent-receipt-request-" + (sameRequest ? 0 : index);
                futures.add(executor.submit(() -> {
                    identity(10L, 3L, "ADMIN");
                    try {
                        start.await();
                        procurement.receiveLines(fixture.purchaseId(), receiptInput(request, null,
                                new MaintenanceProcurementService.ReceiptLine(itemId, 2, 0)));
                        return true;
                    } catch (BizException expected) { return false; }
                    finally { UserContext.clear(); }
                }));
            }
            start.countDown();
            int successes = 0;
            for (var future : futures) if (future.get(15, TimeUnit.SECONDS)) successes++;
            assertEquals(sameRequest ? 2 : 1, successes);
            assertEquals(1, procurement.detail(fixture.purchaseId()).receipts().size());
            assertEquals(2, jdbc.queryForObject("SELECT stock_quantity FROM maintenance_material WHERE id=?", Integer.class, fixture.firstMaterialId()));
        } finally { executor.shutdownNow(); }
    }

    @Test void quoteComparisonUsesDateMinimumPriceLeadTimeAndPagination() {
        var fixture = preparePurchase();
        var today = LocalDate.now(java.time.ZoneId.of("Asia/Shanghai"));
        var slow = createQuote(fixture, "SLOW", "2.50", 3, 5, today, today);
        var fast = createQuote(fixture, "FAST", "2.50", 3, 1, today, today);
        createQuote(fixture, "CHEAP-BULK", "1.00", 4, 1, today, today);
        createQuote(fixture, "EXPIRED", "0.10", 1, 0, today.minusDays(2), today.minusDays(1));
        createQuote(fixture, "FUTURE", "0.10", 1, 0, today.plusDays(1), today.plusDays(2));
        var disabled = createQuote(fixture, "DISABLED", "0.10", 1, 0, today, today);
        procurement.quoteStatus(disabled.getId(), "DISABLED");
        var compared = procurement.compareQuotes(fixture.firstMaterialId(), 3, 1);
        assertEquals(List.of(fast.getId(), slow.getId()), compared.getRecords().stream().map(MaintenanceQuote::getId).toList());
        assertEquals(new BigDecimal("7.50"), compared.getRecords().get(0).getTotalAmount());
        assertEquals(3, procurement.compareQuotes(fixture.firstMaterialId(), 4, 1).getTotal());
        for (int index = 0; index < 21; index++) createQuote(fixture, "PAGE-" + index, "3.00", 1, 1, today, today);
        assertEquals(20, procurement.compareQuotes(fixture.firstMaterialId(), 3, 1).getRecords().size());
        assertEquals(3, procurement.compareQuotes(fixture.firstMaterialId(), 3, 2).getRecords().size());
        assertEquals(20, procurement.quotes(fixture.supplierId(), fixture.firstMaterialId(), 1).getRecords().size());
        assertThrows(BizException.class, () -> procurement.compareQuotes(fixture.firstMaterialId(), 0, 1));
        assertThrows(BizException.class, () -> procurement.compareQuotes(fixture.firstMaterialId(), 1, 0));
    }

    @Test void quotedPurchaseSnapshotsPriceAndInferredDeliveryAndRetriesAfterQuoteDisabled() {
        var fixture = preparePurchase();
        var today = LocalDate.now(java.time.ZoneId.of("Asia/Shanghai"));
        var quote = createQuote(fixture, "SNAPSHOT", "2.50", 3, 5, today, today);
        var input = new MaintenanceProcurementService.PurchaseInput("quoted-purchase-request", fixture.supplierId(), null,
                List.of(new MaintenanceProcurementService.PurchaseLine(fixture.firstMaterialId(), 3, new BigDecimal("2.50"), quote.getId())));
        var purchase = procurement.create(input);
        assertEquals(today.plusDays(5), purchase.getExpectedDeliveryOn());
        assertNull(purchase.getRequestedDeliveryOn());
        assertEquals("SNAPSHOT", procurement.detail(purchase.getId()).items().get(0).getQuoteNo());
        procurement.quoteStatus(quote.getId(), "DISABLED");
        assertEquals(purchase.getId(), procurement.create(input).getId());
        assertThrows(BizException.class, () -> procurement.create(new MaintenanceProcurementService.PurchaseInput(
                "disabled-quote-request", fixture.supplierId(), null, input.lines())));
        assertThrows(BizException.class, () -> procurement.create(new MaintenanceProcurementService.PurchaseInput(
                input.requestId(), fixture.supplierId(), null, input.lines(), null, today.plusDays(5))));
        procurement.receive(purchase.getId());
        assertEquals(new BigDecimal("2.5000"), jdbc.queryForObject("SELECT average_unit_cost FROM maintenance_material WHERE id=?", BigDecimal.class, fixture.firstMaterialId()));
    }

    @Test void quoteValidationAndPurchaseLinkRequireMatchingSupplierMaterialQuantityPriceAndDate() {
        var fixture = preparePurchase();
        var today = LocalDate.now(java.time.ZoneId.of("Asia/Shanghai"));
        var quote = createQuote(fixture, "VALIDATE", "2.50", 3, 0, today, today);
        assertThrows(BizException.class, () -> createQuote(fixture, "VALIDATE", "2.50", 3, 0, today, today));
        for (String price : List.of("-1", "1.001", "1000000")) assertThrows(BizException.class,
                () -> createQuote(fixture, "BAD-PRICE", price, 1, 0, today, today));
        assertThrows(BizException.class, () -> createQuote(fixture, "BAD-MIN", "1", 0, 0, today, today));
        assertThrows(BizException.class, () -> createQuote(fixture, "BAD-LEAD", "1", 1, 366, today, today));
        assertThrows(BizException.class, () -> createQuote(fixture, "BAD-DATE", "1", 1, 0, today, today.minusDays(1)));
        for (var line : List.of(new MaintenanceProcurementService.PurchaseLine(fixture.firstMaterialId(), 2, new BigDecimal("2.50"), quote.getId()),
                new MaintenanceProcurementService.PurchaseLine(fixture.firstMaterialId(), 3, new BigDecimal("2.51"), quote.getId()),
                new MaintenanceProcurementService.PurchaseLine(fixture.secondMaterialId(), 3, new BigDecimal("2.50"), quote.getId()))) {
            assertThrows(BizException.class, () -> procurement.create(new MaintenanceProcurementService.PurchaseInput(
                    "mismatched-quote-request", fixture.supplierId(), null, List.of(line))));
        }
        var another = procurement.saveSupplier(null, new MaintenanceProcurementService.SupplierInput("OTHER", "另一供应商", "联系人", "13800138000", null, "ACTIVE"));
        var validLine = List.of(new MaintenanceProcurementService.PurchaseLine(fixture.firstMaterialId(), 3, new BigDecimal("2.50"), quote.getId()));
        assertThrows(BizException.class, () -> procurement.create(new MaintenanceProcurementService.PurchaseInput("wrong-supplier-request", another.getId(), null, validLine)));
        assertThrows(BizException.class, () -> procurement.create(new MaintenanceProcurementService.PurchaseInput("past-delivery-request", fixture.supplierId(), null, validLine, null, today.minusDays(1))));
        var input = new MaintenanceProcurementService.PurchaseInput("explicit-delivery-request", fixture.supplierId(), null, validLine, null, today.plusDays(2));
        assertEquals(today.plusDays(2), procurement.create(input).getExpectedDeliveryOn());
        assertEquals(procurement.create(input).getId(), procurement.create(input).getId());
    }

    @Test void performanceAggregatesEachPurchaseOnceAndUsesCompletedDeliveryDateBoundaries() {
        var fixture = preparePurchase();
        var today = LocalDate.now(java.time.ZoneId.of("Asia/Shanghai"));
        var first = procurement.detail(fixture.purchaseId()).items().get(0);
        procurement.receiveLines(fixture.purchaseId(), receiptInput("performance-receipt-request", "退一件", new MaintenanceProcurementService.ReceiptLine(first.getId(), 1, 1)));
        procurement.receive(fixture.purchaseId());
        jdbc.update("UPDATE maintenance_purchase SET expected_delivery_on=?,received_at=? WHERE id=?", today, today.atTime(23, 59), fixture.purchaseId());
        var late = procurement.create(new MaintenanceProcurementService.PurchaseInput("performance-late-request", fixture.supplierId(), null, fixture.input().lines()));
        procurement.receive(late.getId());
        jdbc.update("UPDATE maintenance_purchase SET expected_delivery_on=?,received_at=? WHERE id=?", today.minusDays(1), today.atStartOfDay(), late.getId());
        var pending = procurement.create(new MaintenanceProcurementService.PurchaseInput("performance-open-request", fixture.supplierId(), null, fixture.input().lines()));
        jdbc.update("UPDATE maintenance_purchase SET expected_delivery_on=? WHERE id=?", today.minusDays(1), pending.getId());
        var cancelled = procurement.create(new MaintenanceProcurementService.PurchaseInput("performance-cancel-request", fixture.supplierId(), null, fixture.input().lines()));
        procurement.cancel(cancelled.getId(), "取消");
        var summary = procurement.performance(fixture.supplierId()).summary();
        assertEquals(4, summary.getPurchaseCount());
        assertEquals(2, summary.getReceivedCount());
        assertEquals(1, summary.getOpenCount());
        assertEquals(1, summary.getCancelledCount());
        assertEquals(new BigDecimal("70.50"), summary.getOrderedAmount());
        assertEquals(10, summary.getAcceptedQuantity());
        assertEquals(1, summary.getRejectedQuantity());
        assertEquals(new BigDecimal("0.9091"), summary.getAcceptanceRate());
        assertEquals(2, summary.getOnTimeEligibleCount());
        assertEquals(new BigDecimal("0.5000"), summary.getOnTimeRate());
        assertEquals(1, summary.getOverduePurchaseCount());
        jdbc.update("UPDATE maintenance_purchase SET is_deleted=1 WHERE id=?", late.getId());
        jdbc.update("UPDATE maintenance_purchase_item SET is_deleted=1 WHERE id=?", first.getId());
        summary = procurement.performance(fixture.supplierId()).summary();
        assertEquals(3, summary.getPurchaseCount());
        assertEquals(2, summary.getAcceptedQuantity());
        assertEquals(0, summary.getRejectedQuantity());
    }

    @Test void procurementDeliveryFeaturesEnforceAdminTenantSoftDeletionAndEmptyPerformanceSamples() {
        var fixture = preparePurchase();
        var today = LocalDate.now(java.time.ZoneId.of("Asia/Shanghai"));
        var quote = createQuote(fixture, "TENANT", "1.00", 1, 0, today, today);
        var itemId = procurement.detail(fixture.purchaseId()).items().get(0).getId();
        var batch = receiptInput("tenant-receipt-request", null, new MaintenanceProcurementService.ReceiptLine(itemId, 1, 0));
        var summary = procurement.performance(fixture.supplierId()).summary();
        assertNull(summary.getAcceptanceRate());
        assertNull(summary.getOnTimeRate());
        for (String role : List.of("STUDENT", "WORKER")) {
            identity(10L, 3L, role);
            assertThrows(BizException.class, () -> procurement.performance(fixture.supplierId()));
            assertThrows(BizException.class, () -> procurement.compareQuotes(fixture.firstMaterialId(), 1, 1));
            assertThrows(BizException.class, () -> procurement.quotes(null, null, 1));
            assertThrows(BizException.class, () -> createQuote(fixture, "FORBIDDEN", "1", 1, 0, today, today));
            assertThrows(BizException.class, () -> procurement.quoteStatus(quote.getId(), "DISABLED"));
            assertThrows(BizException.class, () -> procurement.receiveLines(fixture.purchaseId(), batch));
        }
        identity(10L, 4L, "ADMIN");
        assertTrue(procurement.compareQuotes(fixture.firstMaterialId(), 1, 1).getRecords().isEmpty());
        assertTrue(procurement.quotes(null, null, 1).getRecords().isEmpty());
        assertThrows(BizException.class, () -> procurement.performance(fixture.supplierId()));
        assertThrows(BizException.class, () -> procurement.receiveLines(fixture.purchaseId(), batch));
        assertThrows(BizException.class, () -> procurement.quoteStatus(quote.getId(), "DISABLED"));
        identity(10L, 3L, "ADMIN");
        jdbc.update("UPDATE maintenance_quote SET is_deleted=1 WHERE id=?", quote.getId());
        assertEquals(0, procurement.compareQuotes(fixture.firstMaterialId(), 1, 1).getTotal());
        jdbc.update("UPDATE maintenance_supplier SET status='DISABLED' WHERE id=?", fixture.supplierId());
        assertEquals(1, procurement.performance(fixture.supplierId()).summary().getPurchaseCount());
    }

    @Test void procurementPaymentApprovalPayoutAndLegacyEndpointGuard() {
        var fixture = preparePurchase();
        procurement.receive(fixture.purchaseId());
        var request = new MaintenanceProcurementService.PaymentApplicationInput(
                "payment-approval-request-01", new BigDecimal("10.00"), "首款");
        var application = procurement.submitPaymentApplication(fixture.purchaseId(), request);
        Long applicationId = application.getId();
        assertEquals("PENDING_APPROVAL", application.getStatus());
        assertEquals(applicationId, procurement.submitPaymentApplication(fixture.purchaseId(), request).getId());
        assertThrows(BizException.class, () -> procurement.submitPaymentApplication(fixture.purchaseId(),
                new MaintenanceProcurementService.PaymentApplicationInput("payment-approval-request-02",
                        new BigDecimal("14.00"), "超出余额")));
        assertThrows(BizException.class, () -> procurement.submitPaymentApplication(fixture.purchaseId(),
                new MaintenanceProcurementService.PaymentApplicationInput(request.requestId(),
                        new BigDecimal("10.00"), "变更备注")));
        identity(10L, 3L, "ADMIN");
        assertThrows(BizException.class, () -> procurement.decidePaymentApplication(applicationId,
                new MaintenanceProcurementService.PaymentDecisionInput(true, "自审")));
        identity(11L, 3L, "ADMIN");
        application = procurement.decidePaymentApplication(application.getId(),
                new MaintenanceProcurementService.PaymentDecisionInput(true, "核对通过"));
        assertEquals("APPROVED", application.getStatus());
        application = procurement.payApprovedApplication(application.getId());
        assertEquals(application.getId(), procurement.payApprovedApplication(application.getId()).getId());
        assertEquals("PAID", application.getStatus());
        assertEquals("mock", application.getChannel());
        assertEquals("MOCK-PAYOUT-payment-approval-request-01", application.getChannelTradeNo());
        assertEquals(new BigDecimal("10.00"), procurement.detail(fixture.purchaseId()).purchase().getPaidAmount());
        assertEquals(1, procurement.detail(fixture.purchaseId()).payments().size());
        assertThrows(BizException.class, () -> procurement.recordPayment(fixture.purchaseId(),
                new MaintenanceProcurementService.PaymentInput("legacy-payment-request-01", BigDecimal.ONE, "BANK", null)));
    }

    private void payThroughApproval(Long purchaseId, String requestId, BigDecimal amount) {
        identity(10L, 3L, "ADMIN");
        var application = procurement.submitPaymentApplication(purchaseId,
                new MaintenanceProcurementService.PaymentApplicationInput(requestId, amount, null));
        identity(11L, 3L, "ADMIN");
        procurement.decidePaymentApplication(application.getId(), new MaintenanceProcurementService.PaymentDecisionInput(true, null));
        procurement.payApprovedApplication(application.getId());
        identity(10L, 3L, "ADMIN");
    }

    @Test void procurementReversalReminderAndArchivedStatementKeepPaymentHistory() {
        var fixture = preparePurchase();
        procurement.receive(fixture.purchaseId());
        payThroughApproval(fixture.purchaseId(), "payment-history-request-01", new BigDecimal("10.00"));
        var payment = procurement.detail(fixture.purchaseId()).payments().get(0);
        var reversal = procurement.requestPaymentReversal(payment.getId(),
                new MaintenanceProcurementService.PaymentReversalInput("payment-reversal-request-01",
                        new BigDecimal("2.00"), "SUPPLIER-RETURN-1", "供应商退回多付款"));
        Long reversalId = reversal.getId();
        assertEquals(reversalId, procurement.requestPaymentReversal(payment.getId(),
                new MaintenanceProcurementService.PaymentReversalInput("payment-reversal-request-01",
                        new BigDecimal("2.00"), "SUPPLIER-RETURN-1", "供应商退回多付款")).getId());
        identity(10L, 3L, "ADMIN");
        assertThrows(BizException.class, () -> procurement.decidePaymentReversal(reversalId,
                new MaintenanceProcurementService.PaymentReversalDecisionInput(true, "自审")));
        identity(12L, 3L, "ADMIN");
        reversal = procurement.decidePaymentReversal(reversal.getId(),
                new MaintenanceProcurementService.PaymentReversalDecisionInput(true, "退回凭证已核对"));
        assertEquals("APPROVED", reversal.getStatus());
        assertEquals(new BigDecimal("8.00"), procurement.detail(fixture.purchaseId()).purchase().getPaidAmount());

        LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Shanghai"));
        jdbc.update("UPDATE maintenance_purchase SET payment_due_on=? WHERE id=?", today.minusDays(1), fixture.purchaseId());
        var firstReminder = procurement.createOverdueReminder(fixture.purchaseId(), today);
        var duplicateReminder = procurement.createOverdueReminder(fixture.purchaseId(), today);
        assertEquals(firstReminder.getId(), duplicateReminder.getId());
        assertEquals("OPEN", firstReminder.getStatus());
        var acknowledged = procurement.acknowledgePaymentReminder(firstReminder.getId());
        assertEquals("ACKNOWLEDGED", acknowledged.getStatus());

        var month = java.time.YearMonth.now(java.time.ZoneId.of("Asia/Shanghai")).minusMonths(1);
        jdbc.update("UPDATE maintenance_purchase SET received_at=? WHERE id=?", month.atEndOfMonth().atTime(12, 0), fixture.purchaseId());
        jdbc.update("UPDATE maintenance_purchase_payment SET create_time=? WHERE purchase_id=?",
                month.atEndOfMonth().atTime(13, 0), fixture.purchaseId());
        jdbc.update("UPDATE maintenance_payment_reversal SET reviewed_at=? WHERE payment_id=?",
                month.atEndOfMonth().atTime(14, 0), payment.getId());
        var statement = procurement.archiveSupplierStatement(fixture.supplierId(), month.toString());
        assertEquals(1, statement.lines().size());
        assertEquals(new BigDecimal("10.00"), statement.lines().get(0).getPaidAmount());
        assertEquals(new BigDecimal("2.00"), statement.lines().get(0).getReversedAmount());
        assertEquals(new BigDecimal("15.50"), statement.lines().get(0).getRemainingAmount());
        var duplicateStatement = procurement.archiveSupplierStatement(fixture.supplierId(), month.toString());
        assertEquals(statement.statement().getId(), duplicateStatement.statement().getId());
    }

    @Test void supplierReconciliationAggregatesReceivedPurchasesAndMultiplePayments() {
        var fixture = preparePurchase();
        var empty = procurement.reconciliation(fixture.supplierId(), "ALL", 1);
        assertEquals(0, empty.summary().getPurchaseCount());
        assertEquals(0, empty.summary().getTotalAmount().signum());
        assertEquals(0, empty.summary().getLedgerAmount().signum());
        assertTrue(empty.purchases().getRecords().isEmpty());
        procurement.receive(fixture.purchaseId());
        payThroughApproval(fixture.purchaseId(), "reconciliation-payment-01", new BigDecimal("10.00"));
        payThroughApproval(fixture.purchaseId(), "reconciliation-payment-02", new BigDecimal("3.50"));
        var second = procurement.create(new MaintenanceProcurementService.PurchaseInput(
                "reconciliation-purchase-02", fixture.supplierId(), null, fixture.input().lines()));
        procurement.receive(second.getId());
        payThroughApproval(second.getId(), "reconciliation-payment-03", new BigDecimal("23.50"));
        procurement.create(new MaintenanceProcurementService.PurchaseInput(
                "reconciliation-still-open", fixture.supplierId(), null, fixture.input().lines()));
        var cancelled = procurement.create(new MaintenanceProcurementService.PurchaseInput(
                "reconciliation-cancelled", fixture.supplierId(), null, fixture.input().lines()));
        procurement.cancel(cancelled.getId(), "取消采购");
        var otherSupplier = procurement.saveSupplier(null, new MaintenanceProcurementService.SupplierInput(
                "SUP-OTHER", "另一供应商", "联系人", "13800138000", null, "ACTIVE"));
        var otherPurchase = procurement.create(new MaintenanceProcurementService.PurchaseInput(
                "reconciliation-other-supplier", otherSupplier.getId(), null, fixture.input().lines()));
        procurement.receive(otherPurchase.getId());
        LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Shanghai"));
        jdbc.update("UPDATE maintenance_purchase SET payment_due_on=? WHERE id IN (?,?)",
                today.minusDays(1), fixture.purchaseId(), second.getId());
        procurement.saveSupplier(fixture.supplierId(), new MaintenanceProcurementService.SupplierInput(
                "SUP-RENAMED", "停用供应商新名称", "联系人", "13800138000", null, "DISABLED"));
        var report = procurement.reconciliation(fixture.supplierId(), "ALL", 1);
        assertEquals(today, report.asOfDate());
        assertEquals("停用供应商新名称", report.supplier().getName());
        assertEquals("材料供应商", report.purchases().getRecords().get(0).getSupplierName());
        var summary = report.summary();
        assertEquals(2, summary.getPurchaseCount());
        assertEquals(0, new BigDecimal("47.00").compareTo(summary.getTotalAmount()));
        assertEquals(0, new BigDecimal("37.00").compareTo(summary.getPaidAmount()));
        assertEquals(0, new BigDecimal("37.00").compareTo(summary.getLedgerAmount()));
        assertEquals(0, new BigDecimal("10.00").compareTo(summary.getRemainingAmount()));
        assertEquals(1, summary.getOverdueCount());
        assertEquals(0, new BigDecimal("10.00").compareTo(summary.getOverdueAmount()));
        assertEquals(0, summary.getDifferenceCount());
        assertEquals(0, summary.getDifferenceAmount().signum());
        assertEquals(2, report.purchases().getTotal());
        var first = report.purchases().getRecords().get(1);
        assertTrue(first.isOverdue());
        assertEquals(0, new BigDecimal("13.50").compareTo(first.getLedgerAmount()));
        assertEquals(0, new BigDecimal("10.00").compareTo(first.getRemainingAmount()));
        assertEquals(0, first.getDifferenceAmount().signum());
        assertEquals("PARTIAL", first.getPaymentStatus());
        assertFalse(report.purchases().getRecords().get(0).isOverdue());
        assertEquals(2, procurement.reconciliation(fixture.supplierId(), "OVERDUE", 1).summary().getPurchaseCount());
    }

    @Test void supplierReconciliationFiltersDueDatesBalancesAndZeroCostPurchases() {
        var fixture = preparePurchase();
        LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Shanghai"));
        seedReconciliationPurchase(800L, fixture.supplierId(), "23.50", "0.00", today.minusDays(1));
        seedReconciliationPurchase(801L, fixture.supplierId(), "23.50", "0.00", today);
        seedReconciliationPurchase(802L, fixture.supplierId(), "23.50", "0.00", today.plusDays(1));
        seedReconciliationPurchase(803L, fixture.supplierId(), "23.50", "0.00", null);
        seedReconciliationPurchase(804L, fixture.supplierId(), "0.00", "0.00", today.minusDays(1));
        var all = procurement.reconciliation(fixture.supplierId(), "ALL", 1);
        assertEquals(5, all.purchases().getTotal());
        assertEquals(4, procurement.reconciliation(fixture.supplierId(), "UNPAID", 1).purchases().getTotal());
        var overdue = procurement.reconciliation(fixture.supplierId(), "OVERDUE", 1);
        assertEquals(1, overdue.purchases().getTotal());
        assertEquals(800L, overdue.purchases().getRecords().get(0).getId());
        assertEquals(1, overdue.summary().getOverdueCount());
        assertEquals(0, new BigDecimal("23.50").compareTo(overdue.summary().getOverdueAmount()));
        assertEquals(0, procurement.reconciliation(fixture.supplierId(), "DIFFERENCE", 1).purchases().getTotal());
        assertEquals("PAID", all.purchases().getRecords().get(0).getPaymentStatus());
        assertFalse(all.purchases().getRecords().get(0).isOverdue());
    }

    @Test void supplierReconciliationDetectsOppositeDifferencesWithoutOffsettingThem() {
        var fixture = preparePurchase();
        seedReconciliationPurchase(800L, fixture.supplierId(), "23.50", "8.00", null);
        seedReconciliationPurchase(801L, fixture.supplierId(), "23.50", "4.00", null);
        // 两张单的差额分别为 +2 和 -2，汇总按绝对值展示，保留逐单差额方向。
        jdbc.update("INSERT INTO maintenance_purchase_payment (id,tenant_id,purchase_id,request_id,amount,payment_reference,recorder_id) "
                + "VALUES (900,3,800,'difference-payment-01',6.00,'BANK-001',10),(901,3,801,'difference-payment-02',6.00,'BANK-002',10)");
        var report = procurement.reconciliation(fixture.supplierId(), "DIFFERENCE", 1);
        assertEquals(2, report.summary().getDifferenceCount());
        assertEquals(0, new BigDecimal("4.00").compareTo(report.summary().getDifferenceAmount()));
        assertEquals(2, report.purchases().getTotal());
        assertEquals(0, new BigDecimal("-2.00").compareTo(report.purchases().getRecords().get(0).getDifferenceAmount()));
        assertEquals(0, new BigDecimal("2.00").compareTo(report.purchases().getRecords().get(1).getDifferenceAmount()));
        // 历史采购单累计付款与流水缺失时，也应显示差异。
        jdbc.update("DELETE FROM maintenance_purchase_payment WHERE id=900");
        var missing = procurement.reconciliation(fixture.supplierId(), "DIFFERENCE", 1);
        assertEquals(2, missing.summary().getDifferenceCount());
        assertEquals(0, new BigDecimal("10.00").compareTo(missing.summary().getDifferenceAmount()));
        assertEquals(0, missing.purchases().getRecords().get(1).getLedgerAmount().signum());
    }

    @Test void supplierReconciliationPagesPurchasesButKeepsCompleteSummary() {
        var fixture = preparePurchase();
        for (long id = 800; id < 821; id++) {
            seedReconciliationPurchase(id, fixture.supplierId(), "1.25", "0.00", null);
        }
        var first = procurement.reconciliation(fixture.supplierId(), "ALL", 1);
        var second = procurement.reconciliation(fixture.supplierId(), "ALL", 2);
        assertEquals(21, first.summary().getPurchaseCount());
        assertEquals(0, new BigDecimal("26.25").compareTo(second.summary().getTotalAmount()));
        assertEquals(21, first.purchases().getTotal());
        assertEquals(21, second.purchases().getTotal());
        assertEquals(20, first.purchases().getRecords().size());
        assertEquals(1, second.purchases().getRecords().size());
        assertEquals(820L, first.purchases().getRecords().get(0).getId());
        assertEquals(800L, second.purchases().getRecords().get(0).getId());
        assertTrue(procurement.reconciliation(fixture.supplierId(), "ALL", 3).purchases().getRecords().isEmpty());
    }

    @Test void supplierReconciliationEnforcesTenantRolesAndLogicalDeletion() {
        var fixture = preparePurchase();
        procurement.receive(fixture.purchaseId());
        payThroughApproval(fixture.purchaseId(), "reconciliation-payment-01", BigDecimal.TEN);
        var payment = procurement.detail(fixture.purchaseId()).payments().get(0);
        seedReconciliationPurchase(800L, fixture.supplierId(), "999.00", "0.00", null);
        seedReconciliationPurchase(801L, fixture.supplierId(), "999.00", "0.00", null);
        jdbc.update("UPDATE maintenance_purchase SET tenant_id=4 WHERE id=800");
        jdbc.update("UPDATE maintenance_purchase SET is_deleted=1 WHERE id=801");
        jdbc.update("INSERT INTO maintenance_purchase_payment (id,tenant_id,purchase_id,request_id,amount,payment_reference,recorder_id) "
                + "VALUES (900,4,?,'foreign-payment',1000.00,'OTHER-TENANT',10),(901,3,?,'deleted-payment',1000.00,'DELETED',10)",
                fixture.purchaseId(), fixture.purchaseId());
        jdbc.update("UPDATE maintenance_purchase_payment SET is_deleted=1 WHERE id=901");
        var report = procurement.reconciliation(fixture.supplierId(), "ALL", 1);
        assertEquals(1, report.summary().getPurchaseCount());
        assertEquals(0, BigDecimal.TEN.compareTo(report.summary().getLedgerAmount()));
        assertEquals(0, report.summary().getDifferenceCount());
        assertEquals(1, report.purchases().getTotal());
        jdbc.update("UPDATE maintenance_purchase_payment SET is_deleted=1 WHERE id=?", payment.getId());
        assertEquals(1, procurement.reconciliation(fixture.supplierId(), "DIFFERENCE", 1).purchases().getTotal());
        for (String role : List.of("STUDENT", "WORKER")) {
            identity(10L, 3L, role);
            assertThrows(BizException.class, () -> procurement.reconciliation(fixture.supplierId(), "ALL", 1));
        }
        identity(10L, 4L, "ADMIN");
        assertThrows(BizException.class, () -> procurement.reconciliation(fixture.supplierId(), "ALL", 1));
        identity(10L, 3L, "ADMIN");
        jdbc.update("UPDATE maintenance_supplier SET is_deleted=1 WHERE id=?", fixture.supplierId());
        assertThrows(BizException.class, () -> procurement.reconciliation(fixture.supplierId(), "ALL", 1));
    }

    @Test void supplierReconciliationRejectsInvalidFiltersAndHttpEndpointUsesDefaults() throws Exception {
        var fixture = preparePurchase();
        for (String view : Arrays.asList(null, "", "PAID", "all")) {
            assertThrows(BizException.class, () -> procurement.reconciliation(fixture.supplierId(), view, 1));
        }
        assertThrows(BizException.class, () -> procurement.reconciliation(fixture.supplierId(), "ALL", 0));
        assertThrows(BizException.class, () -> procurement.reconciliation(fixture.supplierId(), "ALL", 10001));
        assertThrows(BizException.class, () -> procurement.reconciliation(null, "ALL", 1));
        assertThrows(BizException.class, () -> procurement.reconciliation(999999L, "ALL", 1));
        var mvc = org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup(
                new com.sharecampus.order.controller.MaintenanceProcurementController(procurement))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        String path = "/api/v1/order/maintenance/admin/suppliers/" + fixture.supplierId() + "/reconciliation";
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(path))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.summary.purchaseCount").value(0))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.purchases.size").value(20));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(path).param("view", "INVALID"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isBadRequest());
        identity(10L, 3L, "STUDENT");
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(path))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isForbidden());
        identity(10L, 4L, "ADMIN");
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(path))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isNotFound());
    }

    private void seedReconciliationPurchase(long id, Long supplierId, String total, String paid, LocalDate dueOn) {
        jdbc.update("INSERT INTO maintenance_purchase (id,tenant_id,request_id,purchase_no,creator_id,supplier_id,supplier_code,supplier_name,status,total_amount,paid_amount,payment_due_on) "
                + "VALUES (?,3,?,?,10,?,'SUP-FIXTURE','历史供应商','RECEIVED',?,?,?)",
                id, "reconciliation-purchase-" + id, "PO" + id, supplierId, new BigDecimal(total), new BigDecimal(paid), dueOn);
    }

    @Test void procurementRejectsChangedRetryAndPreservesSupplierSnapshot() {
        var fixture = preparePurchase();
        assertThrows(BizException.class, () -> procurement.create(new MaintenanceProcurementService.PurchaseInput(
                fixture.input().requestId(), fixture.supplierId(), "修改说明", fixture.input().lines())));
        assertThrows(BizException.class, () -> procurement.create(new MaintenanceProcurementService.PurchaseInput(
                fixture.input().requestId(), fixture.supplierId(), fixture.input().note(), List.of(
                new MaintenanceProcurementService.PurchaseLine(fixture.firstMaterialId(), 4, new BigDecimal("2.50")),
                fixture.input().lines().get(1)))));
        identity(11L, 3L, "ADMIN");
        assertThrows(BizException.class, () -> procurement.create(fixture.input()));
        identity(10L, 3L, "ADMIN");
        procurement.saveSupplier(fixture.supplierId(), new MaintenanceProcurementService.SupplierInput(
                "SUP-RENAMED", "供应商新名称", "新联系人", "13800138001", null, "DISABLED"));
        assertEquals(fixture.purchaseId(), procurement.create(fixture.input()).getId());
        var reversed = new ArrayList<>(fixture.input().lines());
        Collections.reverse(reversed);
        assertEquals(fixture.purchaseId(), procurement.create(new MaintenanceProcurementService.PurchaseInput(
                fixture.input().requestId(), fixture.supplierId(), fixture.input().note(), reversed)).getId());
        assertEquals("材料供应商", procurement.detail(fixture.purchaseId()).purchase().getSupplierName());
        procurement.receive(fixture.purchaseId());
        assertEquals("RECEIVED", procurement.detail(fixture.purchaseId()).purchase().getStatus());
    }

    @Test void procurementReceiveRollsBackEveryLineOnFailureAndCanRetry() {
        var fixture = preparePurchase();
        jdbc.update("UPDATE maintenance_material SET stock_quantity=? WHERE id=?", Integer.MAX_VALUE, fixture.secondMaterialId());
        assertThrows(BizException.class, () -> procurement.receive(fixture.purchaseId()));
        assertEquals(0, jdbc.queryForObject("SELECT stock_quantity FROM maintenance_material WHERE id=?", Integer.class, fixture.firstMaterialId()));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM maintenance_material_log", Integer.class));
        assertEquals("OPEN", procurement.detail(fixture.purchaseId()).purchase().getStatus());
        assertNull(procurement.detail(fixture.purchaseId()).purchase().getReceiverId());
        jdbc.update("UPDATE maintenance_material SET stock_quantity=0 WHERE id=?", fixture.secondMaterialId());
        procurement.receive(fixture.purchaseId());
        assertEquals(3, jdbc.queryForObject("SELECT stock_quantity FROM maintenance_material WHERE id=?", Integer.class, fixture.firstMaterialId()));
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM maintenance_material_log", Integer.class));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void procurementConcurrentReceiveAndCancelHaveOneAtomicOutcome(boolean cancelSecond) throws Exception {
        var fixture = preparePurchase();
        var start = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        try {
            var first = executor.submit(() -> purchaseAtSameTime(start, fixture.purchaseId(), false));
            var second = executor.submit(() -> purchaseAtSameTime(start, fixture.purchaseId(), cancelSecond));
            start.countDown();
            boolean firstResult = first.get(15, TimeUnit.SECONDS);
            boolean secondResult = second.get(15, TimeUnit.SECONDS);
            if (cancelSecond) assertNotEquals(firstResult, secondResult);
            else assertTrue(firstResult && secondResult);
        } finally {
            executor.shutdownNow();
        }
        boolean received = "RECEIVED".equals(procurement.detail(fixture.purchaseId()).purchase().getStatus());
        assertEquals(received ? 3 : 0, jdbc.queryForObject("SELECT stock_quantity FROM maintenance_material WHERE id=?", Integer.class, fixture.firstMaterialId()));
        assertEquals(received ? 2 : 0, jdbc.queryForObject("SELECT stock_quantity FROM maintenance_material WHERE id=?", Integer.class, fixture.secondMaterialId()));
        assertEquals(received ? 2 : 0, jdbc.queryForObject("SELECT COUNT(*) FROM maintenance_material_log", Integer.class));
    }

    private boolean purchaseAtSameTime(CountDownLatch start, Long purchaseId, boolean cancel) throws InterruptedException {
        identity(10L, 3L, "ADMIN");
        try {
            start.await();
            if (cancel) procurement.cancel(purchaseId, "并发取消");
            else procurement.receive(purchaseId);
            return true;
        } catch (BizException rejected) {
            return false;
        } finally {
            UserContext.clear();
        }
    }

    @Test void procurementConcurrentCreationWithSameRequestMakesOnePurchase() throws Exception {
        var fixture = preparePurchase();
        var input = new MaintenanceProcurementService.PurchaseInput("purchase-concurrent-create", fixture.supplierId(), null, fixture.input().lines());
        var start = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        Callable<Long> create = () -> {
            identity(10L, 3L, "ADMIN");
            try {
                start.await();
                return procurement.create(input).getId();
            } finally { UserContext.clear(); }
        };
        try {
            var first = executor.submit(create);
            var second = executor.submit(create);
            start.countDown();
            assertEquals(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS));
        } finally { executor.shutdownNow(); }
        assertEquals(2, procurement.purchases(null, 1).getTotal());
        assertEquals(4, jdbc.queryForObject("SELECT COUNT(*) FROM maintenance_purchase_item", Integer.class));
    }

    @Test void procurementConcurrentDifferentPurchasesWithReversedLinesUseConsistentMaterialLockOrder() throws Exception {
        var fixture = preparePurchase();
        var reversed = new ArrayList<>(fixture.input().lines());
        Collections.reverse(reversed);
        var secondPurchase = procurement.create(new MaintenanceProcurementService.PurchaseInput(
                "purchase-reversed-lines", fixture.supplierId(), null, reversed));
        var start = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        try {
            var first = executor.submit(() -> purchaseAtSameTime(start, fixture.purchaseId(), false));
            var second = executor.submit(() -> purchaseAtSameTime(start, secondPurchase.getId(), false));
            start.countDown();
            assertTrue(first.get(15, TimeUnit.SECONDS));
            assertTrue(second.get(15, TimeUnit.SECONDS));
        } finally { executor.shutdownNow(); }
        assertEquals(6, jdbc.queryForObject("SELECT stock_quantity FROM maintenance_material WHERE id=?", Integer.class, fixture.firstMaterialId()));
        assertEquals(4, jdbc.queryForObject("SELECT stock_quantity FROM maintenance_material WHERE id=?", Integer.class, fixture.secondMaterialId()));
        assertEquals(4, jdbc.queryForObject("SELECT COUNT(*) FROM maintenance_material_log", Integer.class));
    }

    @Test void procurementInputBoundariesRejectInvalidQuantityPriceAndMissingData() {
        var fixture = preparePurchase();
        for (Integer quantity : Arrays.asList(null, 0, -1, 10001)) {
            assertThrows(BizException.class, () -> procurement.create(new MaintenanceProcurementService.PurchaseInput(
                    "purchase-invalid-quantity", fixture.supplierId(), null, List.of(
                    new MaintenanceProcurementService.PurchaseLine(fixture.firstMaterialId(), quantity, BigDecimal.ONE)))));
        }
        for (BigDecimal price : Arrays.asList(null, new BigDecimal("-0.01"), new BigDecimal("1000000"))) {
            assertThrows(BizException.class, () -> procurement.create(new MaintenanceProcurementService.PurchaseInput(
                    "purchase-invalid-price", fixture.supplierId(), null, List.of(
                    new MaintenanceProcurementService.PurchaseLine(fixture.firstMaterialId(), 1, price)))));
        }
        assertThrows(BizException.class, () -> procurement.create(new MaintenanceProcurementService.PurchaseInput(
                "short", fixture.supplierId(), null, fixture.input().lines())));
        assertThrows(BizException.class, () -> procurement.create(new MaintenanceProcurementService.PurchaseInput(
                "purchase-missing-lines", fixture.supplierId(), null, null)));
        assertThrows(BizException.class, () -> procurement.create(new MaintenanceProcurementService.PurchaseInput(
                "purchase-empty-lines", fixture.supplierId(), null, List.of())));
        assertThrows(BizException.class, () -> procurement.create(new MaintenanceProcurementService.PurchaseInput(
                "purchase-missing-supplier", null, null, fixture.input().lines())));
        assertThrows(BizException.class, () -> procurement.saveSupplier(null, new MaintenanceProcurementService.SupplierInput(
                "INVALID", "供应商", "联系人", "invalid", null, "ACTIVE")));
        assertThrows(BizException.class, () -> procurement.saveSupplier(null, new MaintenanceProcurementService.SupplierInput(
                "INVALID", "供应商", "联系人", "13800138000", null, null)));
        assertEquals(1, procurement.purchases(null, 1).getTotal());
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM maintenance_material_log", Integer.class));
    }

    @Test void procurementRolesTenantAndMaterialReferencesAreEnforced() {
        var fixture = preparePurchase();
        for (String role : List.of("STUDENT", "WORKER")) {
            identity(10L, 3L, role);
            assertThrows(BizException.class, () -> procurement.suppliers());
            assertThrows(BizException.class, () -> procurement.saveSupplier(fixture.supplierId(),
                    new MaintenanceProcurementService.SupplierInput("SUP", "供应商", "联系人", "13800138000", null, "ACTIVE")));
            assertThrows(BizException.class, () -> procurement.detail(fixture.purchaseId()));
            assertThrows(BizException.class, () -> procurement.create(fixture.input()));
            assertThrows(BizException.class, () -> procurement.receive(fixture.purchaseId()));
            assertThrows(BizException.class, () -> procurement.cancel(fixture.purchaseId(), "越权取消"));
        }
        identity(10L, 4L, "ADMIN");
        assertTrue(procurement.purchases(null, 1).getRecords().isEmpty());
        assertThrows(BizException.class, () -> procurement.receive(fixture.purchaseId()));
        assertThrows(BizException.class, () -> procurement.cancel(fixture.purchaseId(), "跨校取消"));
        assertThrows(BizException.class, () -> procurement.create(fixture.input()));
        var supplier = procurement.saveSupplier(null, new MaintenanceProcurementService.SupplierInput(
                "SUP-FIXTURE", "其他学校供应商", "联系人", "13800138000", null, "ACTIVE"));
        assertThrows(BizException.class, () -> procurement.create(new MaintenanceProcurementService.PurchaseInput(
                "purchase-cross-material", supplier.getId(), null, fixture.input().lines())));
        identity(10L, 3L, "ADMIN");
        assertEquals(1, procurement.purchases("OPEN", 1).getTotal());
        assertThrows(BizException.class, () -> procurement.purchases(null, 0));
        assertThrows(BizException.class, () -> procurement.purchases("INVALID", 1));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM maintenance_material_log", Integer.class));
    }

    @Test void procurementCancellationAndPermissionAreTenantScoped() {
        identity(10L, 3L, "ADMIN");
        var material = maintenance.createMaterial("PROC-CANCEL", "取消测试材料", "个");
        var supplier = procurement.saveSupplier(null, new MaintenanceProcurementService.SupplierInput(
                "SUP-CANCEL", "取消供应商", "王师傅", "13900139000", null, "ACTIVE"));
        var purchase = procurement.create(new MaintenanceProcurementService.PurchaseInput("purchase-cancel-0001", supplier.getId(), null, List.of(
                new MaintenanceProcurementService.PurchaseLine(material.getId(), 4, BigDecimal.ONE))));
        procurement.cancel(purchase.getId(), "预算调整");
        procurement.cancel(purchase.getId(), "预算调整");
        assertEquals("CANCELLED", procurement.detail(purchase.getId()).purchase().getStatus());
        assertEquals(0, maintenance.materials().stream().filter(row -> row.getId().equals(material.getId())).findFirst().orElseThrow().getStockQuantity());
        assertThrows(BizException.class, () -> procurement.receive(purchase.getId()));
        identity(11L, 3L, "STUDENT");
        assertThrows(BizException.class, () -> procurement.purchases(null, 1));
        identity(10L, 4L, "ADMIN");
        assertTrue(procurement.suppliers().isEmpty());
        assertThrows(BizException.class, () -> procurement.detail(purchase.getId()));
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
        when(users.address(4L)).thenReturn(Result.success(Map.of("contactName", "student", "campusName", "主校区", "buildingName", "一号楼", "roomNumber", "101")));
        when(product.detail(anyLong(),anyString())).thenReturn(Result.success(Map.of("spu",Map.of("status",1,"categoryId",5,"name","宿舍保洁"),"skus",List.of(Map.of("id","2","price","20.00","stock",1,"name","标准保洁")))));
        when(resources.reserve(anyMap())).thenReturn(Result.success(Map.of("unitPrice","18.00")));
        when(coupons.lock(anyMap())).thenReturn(Result.success(new BigDecimal("3.00")));
        java.util.concurrent.atomic.AtomicLong id=new java.util.concurrent.atomic.AtomicLong(100);
        when(ids.nextId()).thenAnswer(invocation -> id.incrementAndGet()); when(ids.nextOrderNo()).thenReturn("NEW-1");
        Order input=new Order(); input.setSpuId(1L);input.setSkuId(2L);input.setAddressId(4L);
        input.setAppointmentTime(LocalDateTime.now().plusDays(1));input.setCouponId(6L);
        input.setServiceRequest("请清洗宿舍窗台与空调滤网");
        input.setWorkerId(666L);input.setPaidTime(LocalDateTime.now());input.setActualAmount(BigDecimal.ONE);
        var order=service.createOrder(input,7L,3L);
        assertNull(order.getWorkerId());assertNull(order.getPaidTime());assertEquals("PENDING_PAY",order.getStatus());
        assertEquals(0,new BigDecimal("15.00").compareTo(order.getActualAmount()));
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM t_order_snapshot WHERE tenant_id=3",Integer.class));
        assertNotNull(service.detail("NEW-1",7L,"STUDENT").get("snapshot"));
        var snapshot = (cn.hutool.json.JSONObject) service.detail("NEW-1",7L,"STUDENT").get("snapshot");
        assertEquals("请清洗宿舍窗台与空调滤网", snapshot.getStr("serviceRequest"));
        assertThrows(BizException.class, () -> service.detail("NEW-1", 9L, "WORKER"));
        service.pay("NEW-1");
        identity(9L, 3L, "WORKER");
        var workOrder = service.workOrders(true, null, 1, 20, 9L).get(0);
        assertEquals("宿舍保洁", workOrder.getServiceName());
        assertEquals("标准保洁", workOrder.getSkuName());
        assertEquals("主校区 一号楼 101", workOrder.getAddressText());
        assertEquals("请清洗宿舍窗台与空调滤网", workOrder.getServiceRequest());
        assertNotNull(service.detail("NEW-1", 9L, "WORKER").get("snapshot"));
        identity(9L, 4L, "WORKER");
        assertTrue(service.workOrders(true, null, 1, 20, 9L).isEmpty());
        assertThrows(BizException.class, () -> service.detail("NEW-1", 9L, "WORKER"));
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
