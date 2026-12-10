package com.sharecampus.auth.service;

import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.sharecampus.auth.mapper.SysUserMapper;
import com.sharecampus.common.mybatis.MybatisPlusConfig;
import com.sharecampus.common.security.UserContext;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import static org.junit.jupiter.api.Assertions.*;

class SchoolAccountMappingTest {
    @Test void schoolLookupRequiresActiveProfileAndMatchingTenant() throws Exception {
        var source=new DriverManagerDataSource("jdbc:h2:mem:school-auth;MODE=MySQL;DB_CLOSE_DELAY=-1","sa","");
        var jdbc=new JdbcTemplate(source);
        jdbc.execute("DROP ALL OBJECTS");
        jdbc.execute("CREATE TABLE sys_user (id BIGINT PRIMARY KEY,tenant_id BIGINT,phone VARCHAR(20),nickname VARCHAR(50),user_type VARCHAR(20),status INT,is_deleted INT)");
        jdbc.execute("CREATE TABLE school_person_profile (user_id BIGINT,tenant_id BIGINT,external_subject VARCHAR(128),academic_status VARCHAR(20),is_deleted INT)");
        jdbc.update("INSERT INTO sys_user VALUES (7,3,'13800138000','School','STUDENT',1,0),(8,4,'13800138001','Other','ADMIN',1,0)");
        jdbc.update("INSERT INTO school_person_profile VALUES (7,3,'subject-7','ACTIVE',0),(8,4,'subject-7','ACTIVE',0)");
        var factory=new MybatisSqlSessionFactoryBean();
        factory.setDataSource(source);
        var configuration=new com.baomidou.mybatisplus.core.MybatisConfiguration();
        configuration.setMapUnderscoreToCamelCase(true);
        configuration.addMapper(SysUserMapper.class);
        factory.setConfiguration(configuration);
        factory.setPlugins(new MybatisPlusConfig().mybatisPlusInterceptor());
        factory.afterPropertiesSet();
        UserContext.clear();
        try (var session=factory.getObject().openSession()) {
            var users=session.getMapper(SysUserMapper.class);
            assertEquals(7L,users.findForSchool("subject-7",3L).getId());
            assertEquals(8L,users.findForSchool("subject-7",4L).getId());
            assertNull(users.findForSchool("subject-7",5L));
            jdbc.update("UPDATE school_person_profile SET academic_status='INACTIVE' WHERE tenant_id=3");
            session.clearCache();
            assertNull(users.findForSchool("subject-7",3L));
            jdbc.update("UPDATE school_person_profile SET academic_status='ACTIVE',is_deleted=1 WHERE tenant_id=3");
            session.clearCache();
            assertNull(users.findForSchool("subject-7",3L));
        } finally { UserContext.clear(); }
    }
}
