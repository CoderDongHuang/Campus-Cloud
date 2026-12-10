package com.sharecampus.user.service;
import com.sharecampus.user.entity.*;
import com.sharecampus.user.mapper.*;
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

@org.springframework.test.context.TestPropertySource(properties="campus.integration.roster.hmac-secret=01234567890123456789012345678901")
@SpringJUnitConfig(AddressAuthorizationTest.Config.class)
class AddressAuthorizationTest {
    @Configuration
    @EnableTransactionManagement
    @MapperScan("com.sharecampus.user.mapper")
    @Import({UserService.class, SchoolRosterSyncService.class, MybatisPlusConfig.class})
    static class Config {
        @Bean com.fasterxml.jackson.databind.ObjectMapper json() { return new com.fasterxml.jackson.databind.ObjectMapper(); }
        @Bean DataSource dataSource() {
            String mysqlBase = System.getProperty("campus.test.mysql.base-url");
            if (mysqlBase != null) {
                return new DriverManagerDataSource(mysqlBase + "/campus_flow_test_user?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai",
                        "root", System.getenv("CAMPUS_TEST_MYSQL_PASSWORD"));
            }
            return new DriverManagerDataSource("jdbc:h2:mem:user-flow;MODE=MySQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000", "sa", "");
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
        @Bean com.sharecampus.user.feign.TenantPolicyClient policy() { return mock(com.sharecampus.user.feign.TenantPolicyClient.class); }
    }
    @Autowired UserService service;
    @Autowired SchoolRosterSyncService roster;
    @Autowired JdbcTemplate jdbc;
    @Autowired com.sharecampus.user.feign.TenantPolicyClient policy;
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
        reset(policy);
    }
    @AfterEach void cleanup() { UserContext.clear(); }
    private static void identity(Long userId, Long tenantId, String type) {
        UserContext context = new UserContext();
        context.setUserId(userId); context.setTenantId(tenantId); context.setUserType(type); UserContext.set(context);
    }


    private UserAddress address() {
        UserAddress address=new UserAddress();address.setContactName("student");address.setContactPhone("13800138000");
        address.setBuildingName("A");address.setRoomNumber("101");return address;
    }
    @Test void addressCreationOverwritesClientOwnershipAndSupportsNullDefaultFlag() {
        UserAddress address=address();address.setId(666L);address.setTenantId(99L);address.setUserId(8L);
        service.addAddress(address,7L);
        assertNotEquals(666L,address.getId());assertEquals(3L,address.getTenantId());assertEquals(7L,address.getUserId());
        assertEquals(1,service.listAddresses(7L).size());
    }
    @Test void anotherUserCannotUpdateDeleteOrSelectDefault() {
        UserAddress address=address();service.addAddress(address,7L);
        assertThrows(BizException.class, () -> service.updateAddress(address,8L));
        assertThrows(BizException.class, () -> service.deleteAddress(address.getId(),8L));
        assertThrows(BizException.class, () -> service.setDefault(address.getId(),8L));
        assertEquals(1,service.listAddresses(7L).size());
    }
    @Test void crossTenantCannotAccessAddress() {
        UserAddress address=address();service.addAddress(address,7L);identity(7L,4L,"STUDENT");
        assertThrows(BizException.class, () -> service.requireAddress(address.getId(),7L));
        assertTrue(service.listAddresses(7L).isEmpty());
    }
    @Test void approvalEnablesWorkerAccount() {
        when(policy.active()).thenReturn(Result.success(java.util.Map.of("maxOrders", 1000, "maxWorkers", 100)));
        jdbc.update("INSERT INTO sys_user (id,tenant_id,phone,user_type,status) VALUES (7,3,'13800138000','STUDENT',1)");
        WorkerCertification cert=new WorkerCertification();cert.setRealName("worker");service.submitCert(cert,7L);
        service.auditCertification(cert.getId(),true,"approved");
        assertEquals("WORKER",jdbc.queryForObject("SELECT user_type FROM sys_user WHERE id=7",String.class));
        assertThrows(BizException.class, () -> service.auditCertification(cert.getId(),true,"again"));
    }

    @Test void workerQuotaPreventsApprovalAndLeavesAccountUnchanged() {
        when(policy.active()).thenReturn(Result.success(java.util.Map.of("maxOrders",1000,"maxWorkers",1)));
        jdbc.update("INSERT INTO sys_user (id,tenant_id,phone,user_type,status) VALUES (7,3,'13800138000','STUDENT',1),(9,3,'13800138009','WORKER',1)");
        WorkerCertification cert=new WorkerCertification();cert.setRealName("worker");service.submitCert(cert,7L);
        assertThrows(BizException.class, () -> service.auditCertification(cert.getId(),true,"approved"));
        assertEquals("STUDENT",jdbc.queryForObject("SELECT user_type FROM sys_user WHERE id=7",String.class));
        assertEquals(0,service.getCertStatus(7L).getStatus());
    }


    private static final String SECRET = "01234567890123456789012345678901";
    private String rosterBody(long userId, long version, String room, String status) {
        return "[{\"userId\":" + userId + ",\"externalSubject\":\"school-7\",\"personNo\":\"S007\","
                + "\"realName\":\"Student\",\"personType\":\"STUDENT\",\"academicStatus\":\"" + status + "\","
                + "\"campusName\":\"East\",\"buildingName\":\"A\",\"roomNumber\":" + room + ",\"sourceVersion\":" + version + "}]";
    }
    private int sync(String body, String nonce) {
        String timestamp = Long.toString(java.time.Instant.now().getEpochSecond());
        String signature = IntegrationSignature.sign(SECRET, "roster:" + AccessGuard.tenantId(), timestamp, nonce, body);
        return roster.sync(timestamp, nonce, signature, body);
    }
    private void schoolAdmin() {
        identity(1L,3L,"ADMIN");
        jdbc.update("INSERT INTO sys_user (id,tenant_id,phone,user_type,status) VALUES (7,3,'13800138000','STUDENT',1),(8,4,'13800138001','STUDENT',1)");
    }
    @Test void schoolRosterIsIdempotentAndClearsMovedOutDorm() {
        schoolAdmin();
        String body = rosterBody(7,1,"\"101\"","ACTIVE");
        assertEquals(1,sync(body,"batch000000000001"));
        assertEquals(1,sync(body,"batch000000000001"));
        sync(rosterBody(7,2,"null","INACTIVE"),"batch000000000002");
        sync(body,"batch000000000003");
        identity(7L,3L,"STUDENT");
        var profile = roster.mine();
        assertEquals(2L,profile.getSourceVersion());
        assertNull(profile.getRoomNumber());
        assertEquals("INACTIVE",profile.getAcademicStatus());
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM school_person_profile",Integer.class));
    }
    @Test void schoolRosterRejectsTamperingAndUnauthorizedRole() {
        schoolAdmin();
        String body=rosterBody(7,1,"\"101\"","ACTIVE");
        String timestamp=Long.toString(java.time.Instant.now().getEpochSecond());
        String signature=IntegrationSignature.sign(SECRET,"roster:3",timestamp,"batch000000000001",body);
        assertThrows(BizException.class,()->roster.sync(timestamp,"batch000000000001",signature,body.replace("101","102")));
        identity(7L,3L,"STUDENT");
        assertThrows(BizException.class,()->sync(body,"batch000000000001"));
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM school_person_profile",Integer.class));
    }
    @Test void schoolRosterRejectsConflictingBatchAndSourceVersion() {
        schoolAdmin();
        sync(rosterBody(7,1,"\"101\"","ACTIVE"),"batch000000000001");
        assertThrows(BizException.class,()->sync(rosterBody(7,2,"\"102\"","ACTIVE"),"batch000000000001"));
        assertThrows(IllegalArgumentException.class,()->sync(rosterBody(7,1,"\"102\"","ACTIVE"),"batch000000000002"));
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM school_sync_batch",Integer.class));
    }
    @Test void schoolRosterRollsBackEntireBatchAndRejectsForeignAccount() {
        schoolAdmin();
        String body=rosterBody(7,1,"\"101\"","ACTIVE");
        String second=rosterBody(8,1,"\"102\"","ACTIVE").replace("school-7","school-8");
        String batch=body.substring(0,body.length()-1)+","+second.substring(1);
        assertThrows(BizException.class,()->sync(batch,"batch000000000001"));
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM school_person_profile",Integer.class));
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM school_sync_batch",Integer.class));
        sync(body,"batch000000000001");
        identity(7L,4L,"STUDENT");
        assertNull(roster.mine());
    }
    @Test void concurrentSchoolSyncKeepsOneProfileAndOneBatch() throws Exception {
        schoolAdmin();
        ExecutorService executor=Executors.newFixedThreadPool(2);
        Callable<Integer> request=()-> {
            identity(1L,3L,"ADMIN");
            try { return sync(rosterBody(7,1,"\"101\"","ACTIVE"),"batch000000000001"); }
            finally { UserContext.clear(); }
        };
        try {
            var first=executor.submit(request);
            var second=executor.submit(request);
            assertEquals(1,first.get(15,TimeUnit.SECONDS));
            assertEquals(1,second.get(15,TimeUnit.SECONDS));
            assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM school_person_profile",Integer.class));
        } finally { executor.shutdownNow(); }
    }

}
