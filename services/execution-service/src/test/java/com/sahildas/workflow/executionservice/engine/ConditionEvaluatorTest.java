package com.sahildas.workflow.executionservice.engine;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ConditionEvaluatorTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private final ConditionEvaluator evaluator = new ConditionEvaluator(JSON);
    private final JsonNode context = json("""
            {"input": {"amount": 1500, "country": "IN", "tags": ["vip"]},
             "steps": {"fetch": {"status": "COMPLETED", "output": {"status": 200, "body": {"ok": true}}}}}
            """);

    @Test
    void comparesAndCombinesValues() {
        assertThat(evaluator.evaluate("input.amount > 1000", context)).isTrue();
        assertThat(evaluator.evaluate("input.amount > 1000 and input.country == 'IN'", context)).isTrue();
        assertThat(evaluator.evaluate("steps.fetch.output.status == 200 && steps.fetch.output.body.ok", context)).isTrue();
        assertThat(evaluator.evaluate("input.amount < 10 or input.country != 'IN'", context)).isFalse();
        assertThat(evaluator.evaluate("input.tags[0] == 'vip'", context)).isTrue();
    }

    @Test
    void missingValuesReadAsNull() {
        assertThat(evaluator.evaluate("input.missing == null", context)).isTrue();
        assertThat(evaluator.evaluate("input.missing?.deeper == null", context)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "T(java.lang.Runtime).getRuntime().exec('id') != null",
            "new java.io.File('/etc/passwd').exists()",
            "input.country.toLowerCase() == 'in'",
            "@someBean != null",
            "input.amount = 5"
    })
    void sandboxBlocksCodeExecution(String expression) {
        assertThatThrownBy(() -> evaluator.evaluate(expression, context))
                .isInstanceOf(StepFailureException.class)
                .satisfies(e -> assertThat(((StepFailureException) e).isRetryable()).isFalse());
    }

    @Test
    void nonBooleanResultIsAnError() {
        assertThatThrownBy(() -> evaluator.evaluate("input.amount", context))
                .isInstanceOf(StepFailureException.class)
                .hasMessageContaining("true or false");
    }

    private static JsonNode json(String text) {
        try {
            return JSON.readTree(text);
        } catch (Exception e) {
            throw new IllegalArgumentException(e);
        }
    }
}
