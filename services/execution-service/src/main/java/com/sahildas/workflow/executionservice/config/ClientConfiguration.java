package com.sahildas.workflow.executionservice.config;

import com.sahildas.workflow.platform.security.CurrentUser;
import com.sahildas.workflow.platform.web.RequestIdFilter;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;

@Configuration(proxyBeanMethods = false)
public class ClientConfiguration {

    /**
     * Client for workflow-service. Forwards the caller's bearer token and request id, so
     * authorization and log correlation carry across the hop.
     */
    @Bean
    RestClient workflowServiceRestClient(RestClient.Builder builder,
                                         @Value("${platform.clients.workflow-service.url}") String baseUrl,
                                         @Value("${platform.clients.workflow-service.connect-timeout:2s}") Duration connectTimeout,
                                         @Value("${platform.clients.workflow-service.read-timeout:5s}") Duration readTimeout) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(connectTimeout).build());
        factory.setReadTimeout(readTimeout);
        return builder
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .requestInterceptor((request, body, execution) -> {
                    CurrentUser.bearerToken().ifPresent(token -> request.getHeaders().setBearerAuth(token));
                    String requestId = MDC.get(RequestIdFilter.MDC_KEY);
                    if (requestId != null) {
                        request.getHeaders().set(RequestIdFilter.HEADER, requestId);
                    }
                    request.getHeaders().set(HttpHeaders.USER_AGENT, "execution-service");
                    return execution.execute(request, body);
                })
                .build();
    }
}
