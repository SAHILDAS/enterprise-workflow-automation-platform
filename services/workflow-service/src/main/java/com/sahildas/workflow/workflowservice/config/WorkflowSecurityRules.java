package com.sahildas.workflow.workflowservice.config;

import com.sahildas.workflow.platform.security.ApiAuthorizationRules;
import com.sahildas.workflow.platform.security.Scopes;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;

/** Scope requirements, applied only when SECURITY_ENABLED=true. */
@Configuration(proxyBeanMethods = false)
public class WorkflowSecurityRules {

    @Bean
    ApiAuthorizationRules workflowAuthorizationRules() {
        return rules -> rules
                .requestMatchers(HttpMethod.POST, "/api/v1/workflows/*/archive").hasAuthority(Scopes.ADMIN)
                .requestMatchers(HttpMethod.GET, "/api/v1/workflows/**")
                    .hasAnyAuthority(Scopes.WORKFLOWS_READ, Scopes.WORKFLOWS_WRITE, Scopes.ADMIN)
                .requestMatchers("/api/v1/workflows/**").hasAnyAuthority(Scopes.WORKFLOWS_WRITE, Scopes.ADMIN)
                // The execution service forwards the caller's token when starting a run.
                .requestMatchers("/internal/**")
                    .hasAnyAuthority(Scopes.WORKFLOWS_READ, Scopes.EXECUTIONS_WRITE, Scopes.ADMIN);
    }
}
