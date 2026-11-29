package com.sahildas.workflow.platform.config;

import com.sahildas.workflow.platform.error.GlobalProblemHandler;
import com.sahildas.workflow.platform.messaging.AwsMessagingConfiguration;
import com.sahildas.workflow.platform.messaging.MessagingProperties;
import com.sahildas.workflow.platform.messaging.PlatformKafkaConfiguration;
import com.sahildas.workflow.platform.openapi.PlatformApiProperties;
import com.sahildas.workflow.platform.openapi.PlatformOpenApiConfiguration;
import com.sahildas.workflow.platform.outbox.OutboxConfiguration;
import com.sahildas.workflow.platform.outbox.OutboxProperties;
import com.sahildas.workflow.platform.security.PlatformSecurityConfiguration;
import com.sahildas.workflow.platform.security.PlatformSecurityProperties;
import com.sahildas.workflow.platform.web.RequestIdFilter;
import org.springframework.boot.actuate.autoconfigure.security.servlet.ManagementWebSecurityAutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.security.oauth2.resource.servlet.OAuth2ResourceServerAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.Ordered;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Clock;

/**
 * Wires the shared platform building blocks into each service. Runs before Spring Boot's own
 * security auto-configuration so our filter chains replace the defaults.
 */
@AutoConfiguration(before = {
        SecurityAutoConfiguration.class,
        ManagementWebSecurityAutoConfiguration.class,
        OAuth2ResourceServerAutoConfiguration.class
})
@EnableScheduling
@EnableConfigurationProperties({
        PlatformSecurityProperties.class,
        OutboxProperties.class,
        MessagingProperties.class,
        PlatformApiProperties.class
})
@Import({
        GlobalProblemHandler.class,
        PlatformSecurityConfiguration.class,
        OutboxConfiguration.class,
        PlatformKafkaConfiguration.class,
        AwsMessagingConfiguration.class,
        PlatformOpenApiConfiguration.class
})
public class PlatformAutoConfiguration {

    /** Injectable clock so time-dependent logic is testable. */
    @Bean
    @ConditionalOnMissingBean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    FilterRegistrationBean<RequestIdFilter> requestIdFilter() {
        FilterRegistrationBean<RequestIdFilter> registration = new FilterRegistrationBean<>(new RequestIdFilter());
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
        return registration;
    }
}
