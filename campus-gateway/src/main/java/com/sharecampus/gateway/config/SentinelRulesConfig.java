package com.sharecampus.gateway.config;

import com.alibaba.csp.sentinel.datasource.nacos.NacosDataSource;
import com.alibaba.csp.sentinel.slots.block.flow.FlowRule;
import com.alibaba.csp.sentinel.slots.block.flow.FlowRuleManager;
import com.alibaba.csp.sentinel.slots.block.degrade.DegradeRule;
import com.alibaba.csp.sentinel.slots.block.degrade.DegradeRuleManager;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.util.List;
import java.util.Properties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "campus.sentinel.enabled", havingValue = "true", matchIfMissing = true)
public class SentinelRulesConfig {
    @Value("${spring.cloud.nacos.config.server-addr:localhost:8848}") private String address;
    @Value("${spring.cloud.nacos.config.namespace:campus-cloud}") private String namespace;
    @Value("${spring.cloud.nacos.config.username:}") private String username;
    @Value("${spring.cloud.nacos.config.password:}") private String password;
    private NacosDataSource<List<FlowRule>> flow;
    private NacosDataSource<List<DegradeRule>> degrade;
    private final ObjectMapper mapper = new ObjectMapper();

    @PostConstruct
    public void initialize() {
        Properties properties = new Properties();
        properties.setProperty("serverAddr", address);
        properties.setProperty("namespace", namespace);
        properties.setProperty("username", username);
        properties.setProperty("password", password);
        flow = new NacosDataSource<>(properties, "DEFAULT_GROUP", "campus-gateway-flow.json",
                value -> parse(value, new TypeReference<List<FlowRule>>() {}));
        degrade = new NacosDataSource<>(properties, "DEFAULT_GROUP", "campus-gateway-degrade.json",
                value -> parse(value, new TypeReference<List<DegradeRule>>() {}));
        FlowRuleManager.register2Property(flow.getProperty());
        DegradeRuleManager.register2Property(degrade.getProperty());
    }

    private <T> T parse(String value, TypeReference<T> type) {
        try {
            return mapper.readValue(value == null || value.isBlank() ? "[]" : value, type);
        } catch (Exception error) {
            throw new IllegalArgumentException("Invalid Sentinel rules", error);
        }
    }

    @PreDestroy
    public void close() throws Exception {
        if (flow != null) flow.close();
        if (degrade != null) degrade.close();
    }
}
