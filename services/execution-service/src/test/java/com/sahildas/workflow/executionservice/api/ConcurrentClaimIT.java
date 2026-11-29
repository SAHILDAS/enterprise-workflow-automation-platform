package com.sahildas.workflow.executionservice.api;

import com.sahildas.workflow.executionservice.engine.StepClaimer;
import com.sahildas.workflow.executionservice.support.EngineIntegrationTest;
import com.sahildas.workflow.executionservice.support.Workflows;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Several workers polling at once must never claim the same step twice. */
@EngineIntegrationTest
@TestPropertySource(properties = "platform.engine.enabled=false")
class ConcurrentClaimIT {

    @Autowired
    MockMvc mvc;

    @Autowired
    StepClaimer claimer;

    @Test
    void competingWorkersClaimDisjointSteps() throws Exception {
        Workflows.reset();
        UUID workflowId = Workflows.publish(List.of(Workflows.log("only", "hi")));
        int runs = 40;
        for (int i = 0; i < runs; i++) {
            mvc.perform(post("/api/v1/executions").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"workflowId\": \"" + workflowId + "\"}"))
                    .andExpect(status().isCreated());
        }

        List<Callable<List<StepClaimer.ClaimedStep>>> workers = new ArrayList<>();
        for (int w = 0; w < 4; w++) {
            String workerId = "worker-" + w;
            workers.add(() -> {
                List<StepClaimer.ClaimedStep> mine = new ArrayList<>();
                List<StepClaimer.ClaimedStep> batch;
                do {
                    batch = claimer.claim(workerId, 3, Duration.ofMinutes(1));
                    mine.addAll(batch);
                } while (!batch.isEmpty());
                return mine;
            });
        }
        List<UUID> claimed = new ArrayList<>();
        try (var pool = Executors.newFixedThreadPool(4)) {
            for (Future<List<StepClaimer.ClaimedStep>> result : pool.invokeAll(workers)) {
                result.get().forEach(c -> claimed.add(c.stepId()));
            }
        }
        Set<UUID> unique = new HashSet<>(claimed);
        assertThat(claimed).hasSizeGreaterThanOrEqualTo(runs);
        assertThat(unique).hasSameSizeAs(claimed);
    }
}
