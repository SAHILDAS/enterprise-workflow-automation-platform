package com.sahildas.workflow.workflowservice.validation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sahildas.workflow.contracts.definition.Branch;
import com.sahildas.workflow.contracts.definition.RetryPolicy;
import com.sahildas.workflow.contracts.definition.StepDefinition;
import com.sahildas.workflow.contracts.definition.StepType;
import com.sahildas.workflow.platform.error.FieldProblem;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DefinitionValidatorTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final DefinitionValidator validator = new DefinitionValidator();

    @Test
    void acceptsAValidBranchingWorkflow() {
        List<StepDefinition> steps = List.of(
                http("fetch", "check"),
                condition("check", "notify", new Branch("steps.fetch.output.status == 200", "approve")),
                approval("approve", "notify"),
                notification("notify", null));

        assertThat(validator.validate(steps)).isEmpty();
    }

    @Test
    void rejectsEmptyDefinition() {
        assertThat(validator.validate(List.of())).extracting(FieldProblem::field).containsExactly("steps");
    }

    @Test
    void reportsDuplicateKeysAndUnknownTargets() {
        List<FieldProblem> problems = validator.validate(List.of(
                http("a", "missing"),
                http("a", null)));

        assertThat(problems).extracting(FieldProblem::field)
                .contains("steps[1].key", "steps[0].next");
    }

    @Test
    void detectsCycles() {
        List<FieldProblem> problems = validator.validate(List.of(
                http("a", "b"),
                http("b", "a")));

        assertThat(problems).singleElement()
                .satisfies(p -> assertThat(p.message()).contains("cycle"));
    }

    @Test
    void detectsUnreachableSteps() {
        List<FieldProblem> problems = validator.validate(List.of(
                http("a", null),
                http("orphan", null)));

        assertThat(problems).singleElement()
                .satisfies(p -> assertThat(p.field()).isEqualTo("steps[1]"));
    }

    @Test
    void validatesTypeSpecificConfig() {
        List<FieldProblem> problems = validator.validate(List.of(
                step("call", StepType.HTTP, "{\"method\":\"FETCH\",\"url\":\"ftp://x\"}", "wait"),
                step("wait", StepType.DELAY, "{\"duration\":\"ten minutes\"}", "tell"),
                step("tell", StepType.NOTIFICATION, "{\"channel\":\"WEBHOOK\"}", null)));

        assertThat(problems).extracting(FieldProblem::field).containsExactlyInAnyOrder(
                "steps[0].config.method",
                "steps[0].config.url",
                "steps[1].config.duration",
                "steps[2].config.message",
                "steps[2].config.url");
    }

    @Test
    void rejectsUnparseableConditionAndBranchesOnOtherTypes() {
        StepDefinition badCondition = new StepDefinition("c", "c", StepType.CONDITION, null, null, null, null,
                List.of(new Branch("input.amount >", "end")));
        StepDefinition httpWithBranches = new StepDefinition("end", "end", StepType.HTTP,
                config("{\"url\":\"https://example.com\"}"), null, null, null, List.of(new Branch("true", "c")));

        List<FieldProblem> problems = validator.validate(List.of(badCondition, httpWithBranches));

        assertThat(problems).extracting(FieldProblem::field)
                .contains("steps[0].branches[0].when", "steps[1].branches");
    }

    @Test
    void enforcesRetryAndTimeoutBounds() {
        StepDefinition step = new StepDefinition("a", "a", StepType.HTTP, config("{\"url\":\"https://x.io\"}"),
                new RetryPolicy(50, -1L, 0.5, null), 3600, null, List.of());

        assertThat(validator.validate(List.of(step))).extracting(FieldProblem::field).containsExactlyInAnyOrder(
                "steps[0].retryPolicy.maxAttempts",
                "steps[0].retryPolicy.initialDelayMs",
                "steps[0].retryPolicy.multiplier",
                "steps[0].timeoutSeconds");
    }

    private static StepDefinition http(String key, String next) {
        return step(key, StepType.HTTP, "{\"method\":\"GET\",\"url\":\"https://api.example.com/items\"}", next);
    }

    private static StepDefinition approval(String key, String next) {
        return step(key, StepType.APPROVAL, "{\"assignees\":[\"alice\"],\"expiresAfter\":\"P1D\"}", next);
    }

    private static StepDefinition notification(String key, String next) {
        return step(key, StepType.NOTIFICATION, "{\"channel\":\"LOG\",\"message\":\"done\"}", next);
    }

    private static StepDefinition condition(String key, String elseNext, Branch branch) {
        return new StepDefinition(key, key, StepType.CONDITION, null, null, null, elseNext, List.of(branch));
    }

    private static StepDefinition step(String key, StepType type, String config, String next) {
        return new StepDefinition(key, key, type, config(config), null, null, next, List.of());
    }

    private static JsonNode config(String json) {
        try {
            return JSON.readTree(json);
        } catch (Exception e) {
            throw new IllegalArgumentException(e);
        }
    }
}
