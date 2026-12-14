package com.sharecampus.common.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisPassword;
import org.springframework.data.redis.connection.RedisSentinelConfiguration;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "campus.redis.sentinel.enabled", havingValue = "true")
public class RedisSentinelConfig {
    @Bean
    public RedisSentinelConfiguration redisSentinelConfiguration(
            @Value("${campus.redis.sentinel.master:campus-master}") String master,
            @Value("${campus.redis.sentinel.nodes:localhost:26379,localhost:26380,localhost:26381}") String nodes,
            @Value("${spring.data.redis.password}") String password,
            @Value("${campus.redis.sentinel.password:${spring.data.redis.password}}") String sentinelPassword) {
        RedisSentinelConfiguration config = new RedisSentinelConfiguration().master(master);
        for (String node : nodes.split(",")) {
            String[] address = node.trim().split(":", 2);
            if (address.length != 2) throw new IllegalArgumentException("Invalid Sentinel address " + node);
            config.sentinel(address[0], Integer.parseInt(address[1]));
        }
        config.setPassword(RedisPassword.of(password));
        config.setSentinelPassword(RedisPassword.of(sentinelPassword));
        return config;
    }
}
