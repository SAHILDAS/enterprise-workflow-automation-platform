package com.sahildas.workflow.executionservice;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@SpringBootApplication
@ConfigurationPropertiesScan
@EntityScan(basePackages = {
        "com.sahildas.workflow.executionservice",
        "com.sahildas.workflow.platform"
})
@EnableJpaRepositories(basePackages = {
        "com.sahildas.workflow.executionservice",
        "com.sahildas.workflow.platform"
})
public class ExecutionServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(ExecutionServiceApplication.class, args);
    }
}
