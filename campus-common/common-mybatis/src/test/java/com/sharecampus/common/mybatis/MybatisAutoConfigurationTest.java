package com.sharecampus.common.mybatis;

import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.sharecampus.common.security.SecurityAutoConfiguration;
import com.sharecampus.common.security.UserContext;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.junit.jupiter.api.Assertions.*;

class MybatisAutoConfigurationTest {
    @TableName("auto_entity")
    static class Entity extends BaseEntity {}
    interface EntityMapper extends BaseMapper<Entity> {}

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration(exclude = SecurityAutoConfiguration.class)
    @MapperScan(basePackageClasses = MybatisAutoConfigurationTest.class)
    static class Application {}

    @Test void normalBootEntryLoadsTenantPagingAndAuditFields() {
        new ApplicationContextRunner().withUserConfiguration(Application.class)
                .withPropertyValues("spring.datasource.url=jdbc:h2:mem:auto-config;MODE=MySQL",
                        "spring.datasource.driver-class-name=org.h2.Driver",
                        "spring.datasource.username=sa", "spring.datasource.password=",
                        "spring.datasource.type=com.zaxxer.hikari.HikariDataSource")
                .run(context -> {
                    assertNull(context.getStartupFailure());
                    assertEquals(2, context.getBean(MybatisPlusInterceptor.class).getInterceptors().size());
                    assertNotNull(context.getBean(AutoFillMetaObjectHandler.class));
                    JdbcTemplate jdbc = context.getBean(JdbcTemplate.class);
                    jdbc.execute("CREATE TABLE auto_entity (id BIGINT PRIMARY KEY, tenant_id BIGINT, create_time TIMESTAMP, update_time TIMESTAMP, is_deleted INT DEFAULT 0)");
                    EntityMapper mapper = context.getBean(EntityMapper.class);
                    UserContext identity = new UserContext();
                    identity.setTenantId(3L);
                    UserContext.set(identity);
                    try {
                        Entity entity = new Entity();
                        mapper.insert(entity);
                        assertNotNull(entity.getCreateTime());
                        assertEquals(3L, mapper.selectById(entity.getId()).getTenantId());
                        identity.setTenantId(4L);
                        assertNull(mapper.selectById(entity.getId()));
                        assertEquals(0L, mapper.selectCount(null));
                    } finally { UserContext.clear(); }
                });
    }
}
