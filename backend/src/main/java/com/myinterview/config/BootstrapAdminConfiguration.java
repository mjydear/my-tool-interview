package com.myinterview.config;

import com.myinterview.service.UserService;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Opt-in bootstrap for a first production administrator.
 *
 * <p>The bean is absent unless explicitly enabled. It intentionally does
 * nothing in demo mode, where UserService retains the isolated demo account.
 * No password is ever emitted to logs or API responses.</p>
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(BootstrapAdminProperties.class)
@ConditionalOnExpression("${app.bootstrap-admin.enabled:false} && !${app.demo-mode:true}")
public class BootstrapAdminConfiguration {
    @Bean
    ApplicationRunner bootstrapAdministrator(UserService users,
                                              BootstrapAdminProperties properties) {
        return ignored -> {
            users.bootstrapAdministrator(properties.getEmail(), properties.getPassword());
        };
    }
}
