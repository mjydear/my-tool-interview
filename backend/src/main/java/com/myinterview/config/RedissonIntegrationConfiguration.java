package com.myinterview.config;

import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Creates a Redisson client only when distributed locking is explicitly
 * enabled. The ordinary Spring Redis connection remains independent from this
 * optional client.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "app.integrations.redisson", name = "enabled", havingValue = "true")
public class RedissonIntegrationConfiguration {
    @Bean(destroyMethod = "shutdown")
    RedissonClient redissonClient(@Value("${app.integrations.redisson.address:}") String address,
                                  @Value("${app.integrations.redisson.password:}") String password,
                                  @Value("${spring.data.redis.host:localhost}") String redisHost,
                                  @Value("${spring.data.redis.port:6379}") int redisPort,
                                  @Value("${spring.data.redis.password:}") String springRedisPassword) {
        Config config = new Config();
        String effectiveAddress = address == null || address.isBlank()
                ? "redis://" + redisHost + ":" + Math.max(1, redisPort) : address;
        String effectivePassword = password == null || password.isBlank() ? springRedisPassword : password;
        var singleServer = config.useSingleServer().setAddress(effectiveAddress);
        if (effectivePassword != null && !effectivePassword.isBlank()) singleServer.setPassword(effectivePassword);
        return Redisson.create(config);
    }
}
