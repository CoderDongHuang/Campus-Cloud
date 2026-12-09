package com.sharecampus.product.service;
import com.sharecampus.product.entity.*;
import com.sharecampus.product.mapper.*;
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

@SpringJUnitConfig(ReservationIntegrationTest.Config.class)
class ReservationIntegrationTest {
    @Configuration
    @EnableTransactionManagement
    @MapperScan("com.sharecampus.product.mapper")
    @Import({ReservationService.class, MybatisPlusConfig.class})
    static class Config {
        @Bean DataSource dataSource() {
            String mysqlBase = System.getProperty("campus.test.mysql.base-url");
            if (mysqlBase != null) {
                return new DriverManagerDataSource(mysqlBase + "/campus_flow_test_product?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai",
                        "root", System.getenv("CAMPUS_TEST_MYSQL_PASSWORD"));
            }
            return new DriverManagerDataSource("jdbc:h2:mem:product-flow;MODE=MySQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000", "sa", "");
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
    @Autowired ReservationService service;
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


    private LocalDateTime appointment() { return LocalDateTime.now().plusDays(1).withMinute(10); }
    private void seed(int stock) {
        jdbc.update("INSERT INTO product_spu (id,tenant_id,category_id,name,status) VALUES (1,3,1,'service',1)");
        jdbc.update("INSERT INTO product_sku (id,tenant_id,spu_id,name,price,stock) VALUES (2,3,1,'standard',12.50,?)",stock);
    }
    @Test void reservationAndReleaseAreIdempotent() {
        seed(2);
        service.reserve("ORD-1",2L,appointment());service.reserve("ORD-1",2L,appointment());
        assertEquals(1,jdbc.queryForObject("SELECT stock FROM product_sku WHERE id=2",Integer.class));
        service.release("ORD-1");service.release("ORD-1");
        assertEquals(2,jdbc.queryForObject("SELECT stock FROM product_sku WHERE id=2",Integer.class));
    }
    @Test void hourlyCapacityPreventsSixthBooking() {
        seed(10);
        for (int index=0;index<5;index++) service.reserve("ORD-"+index,2L,appointment());
        assertThrows(BizException.class, () -> service.reserve("SIXTH",2L,appointment()));
        assertEquals(5,jdbc.queryForObject("SELECT stock FROM product_sku WHERE id=2",Integer.class));
    }
    @Test void concurrentLastStockHasOneWinner() throws Exception {
        seed(1);ExecutorService executor=Executors.newFixedThreadPool(2);
        try {
            List<Future<Boolean>> requests=new ArrayList<>();
            for(int index=0;index<2;index++) {
                String orderNo="ORD-"+index;
                requests.add(executor.submit(() -> {
                    identity(7L,3L,"STUDENT");
                    try { service.reserve(orderNo,2L,appointment());return true; }
                    catch(BizException expected) {return false;}
                    finally {UserContext.clear();}
                }));
            }
            assertNotEquals(requests.get(0).get(15,TimeUnit.SECONDS),requests.get(1).get(15,TimeUnit.SECONDS));
            assertEquals(0,jdbc.queryForObject("SELECT stock FROM product_sku WHERE id=2",Integer.class));
        } finally {executor.shutdownNow();}
    }
    @Test void wrongTenantCannotReserveSku() {
        seed(1);identity(7L,4L,"STUDENT");
        assertThrows(BizException.class, () -> service.reserve("ORD-1",2L,appointment()));
    }
    @Test void pastAppointmentsAreRejected() {
        seed(1);assertThrows(BizException.class, () -> service.reserve("ORD-1",2L,LocalDateTime.now().minusHours(1)));
    }

}
