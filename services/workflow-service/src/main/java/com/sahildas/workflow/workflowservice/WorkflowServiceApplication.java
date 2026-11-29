package com.sahildas.workflow.workflowservice;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@SpringBootApplication
@EntityScan(basePackages = {
        "com.sahildas.workflow.workflowservice",
        "com.sahildas.workflow.platform"
})
@EnableJpaRepositories(basePackages = {
        "com.sahildas.workflow.workflowservice",
        "com.sahildas.workflow.platform"
})
public class WorkflowServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(WorkflowServiceApplication.class, args);
    }
}
