package com.sharecampus.review.service;
import com.sharecampus.review.entity.*;
import com.sharecampus.review.mapper.*;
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

@SpringJUnitConfig(ReviewIntegrationTest.Config.class)
class ReviewIntegrationTest {
    @Configuration
    @EnableTransactionManagement
    @MapperScan("com.sharecampus.review.mapper")
    @Import({ReviewService.class, MybatisPlusConfig.class})
    static class Config {
        @Bean DataSource dataSource() {
            String mysqlBase = System.getProperty("campus.test.mysql.base-url");
            if (mysqlBase != null) {
                return new DriverManagerDataSource(mysqlBase + "/campus_flow_test_review?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai",
                        "root", System.getenv("CAMPUS_TEST_MYSQL_PASSWORD"));
            }
            return new DriverManagerDataSource("jdbc:h2:mem:review-flow;MODE=MySQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000", "sa", "");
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
        @Bean com.sharecampus.review.feign.OrderAccessClient orders() { return mock(com.sharecampus.review.feign.OrderAccessClient.class); }
        @Bean com.sharecampus.review.feign.ReviewFileClient files() { return mock(com.sharecampus.review.feign.ReviewFileClient.class); }
    }
    @Autowired ReviewService service;
    @Autowired JdbcTemplate jdbc;
    @Autowired com.sharecampus.review.feign.OrderAccessClient orders;
    @Autowired com.sharecampus.review.feign.ReviewFileClient files;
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
        reset(orders,files);
    }
    @AfterEach void cleanup() { UserContext.clear(); }
    private static void identity(Long userId, Long tenantId, String type) {
        UserContext context = new UserContext();
        context.setUserId(userId); context.setTenantId(tenantId); context.setUserType(type); UserContext.set(context);
    }


    private OrderReview input(int score) {
        OrderReview review=new OrderReview();review.setOrderId(1L);review.setRating(score);review.setContent("good");return review;
    }
    private void completedOrder() {
        when(orders.reviewInfo(1L)).thenReturn(Result.success(Map.of("status","COMPLETED","userId","7","workerId","9")));
    }
    @ParameterizedTest @ValueSource(ints={0,6}) void invalidScoresNeverPersist(int score) {
        assertThrows(BizException.class, () -> service.submit(input(score)));
        verifyNoInteractions(orders);
    }
    @Test void incompleteOrForeignOrderCannotBeReviewed() {
        when(orders.reviewInfo(1L)).thenReturn(Result.success(Map.of("status","IN_PROGRESS","userId","7","workerId","9")));
        assertThrows(BizException.class, () -> service.submit(input(5)));
        when(orders.reviewInfo(1L)).thenReturn(Result.success(Map.of("status","COMPLETED","userId","8","workerId","9")));
        assertThrows(BizException.class, () -> service.submit(input(5)));
    }
    @Test void duplicateReviewRejectedAndApprovalUpdatesRatingOnce() {
        completedOrder();var review=input(5);review.setWorkerId(666L);service.submit(review);
        assertEquals(9L,review.getWorkerId());assertEquals("PENDING",review.getStatus());
        identity(10L,3L,"ADMIN");
        assertTrue(service.listByWorker(9L).isEmpty());
        identity(7L,3L,"STUDENT");
        assertThrows(BizException.class, () -> service.submit(input(5)));
        identity(10L,3L,"ADMIN");
        service.approveReview(review.getId());service.approveReview(review.getId());
        assertEquals(1,service.getWorkerRating(9L).getReviewCount());assertEquals(1,service.listByWorker(9L).size());
    }
    @Test void uploadedImagesUseFileServiceAndRequireReviewOwner() {
        completedOrder();var review=input(4);service.submit(review);
        var image=new org.springframework.mock.web.MockMultipartFile("file","test.png","image/png",new byte[]{1,2,3});
        when(files.upload(any())).thenReturn(Result.success("/api/v1/file/3_7_image.png"));
        assertEquals(List.of("/api/v1/file/3_7_image.png"),service.saveImages(review.getId(),List.of(image)));
        identity(8L,3L,"STUDENT");assertThrows(BizException.class, () -> service.saveImages(review.getId(),List.of(image)));
        verify(files,times(1)).upload(any());
    }

    @Test void reviewDetailsAreHiddenFromWorkersAndOtherStudents() {
        completedOrder();
        var review = input(5);
        service.submit(review);
        service.approveReview(review.getId());
        assertNotNull(service.getByOrderId(1L));
        identity(8L, 3L, "STUDENT");
        assertNull(service.getByOrderId(1L));
        identity(9L, 3L, "WORKER");
        assertThrows(BizException.class, () -> service.getByOrderId(1L));
        assertThrows(BizException.class, () -> service.listByWorker(9L));
        identity(10L, 3L, "ADMIN");
        assertNotNull(service.getByOrderId(1L));
        assertEquals(1, service.adminReviews().size());
    }

}
