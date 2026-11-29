package com.sahildas.workflow.executionservice.config;

import com.sahildas.workflow.platform.security.ApiAuthorizationRules;
import com.sahildas.workflow.platform.security.Scopes;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;

/** Scope requirements, applied only when SECURITY_ENABLED=true. */
@Configuration(proxyBeanMethods = false)
public class ExecutionSecurityRules {

    @Bean
    ApiAuthorizationRules executionAuthorizationRules() {
        return rules -> rules
                .requestMatchers(HttpMethod.POST, "/api/v1/executions/*/steps/*/approve",
                        "/api/v1/executions/*/steps/*/reject")
                    .hasAnyAuthority(Scopes.APPROVALS_DECIDE, Scopes.ADMIN)
                .requestMatchers(HttpMethod.GET, "/api/v1/approvals/**")
                    .hasAnyAuthority(Scopes.APPROVALS_DECIDE, Scopes.EXECUTIONS_READ, Scopes.ADMIN)
                .requestMatchers(HttpMethod.GET, "/api/v1/executions/**")
                    .hasAnyAuthority(Scopes.EXECUTIONS_READ, Scopes.EXECUTIONS_WRITE, Scopes.ADMIN)
                .requestMatchers("/api/v1/executions/**").hasAnyAuthority(Scopes.EXECUTIONS_WRITE, Scopes.ADMIN);
    }
}
