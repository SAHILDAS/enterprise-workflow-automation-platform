package com.sahildas.workflow.executionservice.support;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.PostgreSQLContainer;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Full application against a real PostgreSQL, with one WireMock server playing both the
 * workflow service (definition snapshots) and the external APIs that HTTP steps call.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(EngineIntegrationTest.Infrastructure.class)
public @interface EngineIntegrationTest {

    @TestConfiguration(proxyBeanMethods = false)
    class Infrastructure {

        @Bean
        @ServiceConnection
        PostgreSQLContainer<?> postgres() {
            return Shared.POSTGRES;
        }

        @Bean
        DynamicPropertyRegistrar wireMockProperties() {
            return registry -> registry.add("platform.clients.workflow-service.url", Shared.WIREMOCK::baseUrl);
        }
    }

    final class Shared {
        public static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");
        public static final WireMockServer WIREMOCK = new WireMockServer(WireMockConfiguration.options().dynamicPort());

        static {
            POSTGRES.start();
            WIREMOCK.start();
        }

        private Shared() {
        }
    }
}
