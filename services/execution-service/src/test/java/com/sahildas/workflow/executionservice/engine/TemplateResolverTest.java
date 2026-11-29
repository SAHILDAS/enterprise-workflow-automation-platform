package com.sahildas.workflow.executionservice.engine;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TemplateResolverTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private final TemplateResolver resolver = new TemplateResolver();
    private final JsonNode context = json("""
            {"input": {"orderId": 42, "customer": {"name": "Ada", "tags": ["a", "b"]}},
             "steps": {"fetch": {"output": {"body": {"total": 99.5}}}}}
            """);

    @Test
    void interpolatesInsideStrings() {
        assertThat(resolver.resolveString("https://api/orders/{{input.orderId}}?n={{ input.customer.name }}", context))
                .isEqualTo("https://api/orders/42?n=Ada");
    }

    @Test
    void wholeValuePlaceholderKeepsJsonType() {
        JsonNode body = resolver.resolve(json("""
                {"id": "{{input.orderId}}", "customer": "{{input.customer}}", "total": "{{steps.fetch.output.body.total}}",
                 "label": "Order {{input.orderId}}", "tag": "{{input.customer.tags.1}}"}
                """), context);
        assertThat(body.get("id").isInt()).isTrue();
        assertThat(body.get("customer").get("name").asText()).isEqualTo("Ada");
        assertThat(body.get("total").asDouble()).isEqualTo(99.5);
        assertThat(body.get("label").asText()).isEqualTo("Order 42");
        assertThat(body.get("tag").asText()).isEqualTo("b");
    }

    @Test
    void missingValueFailsPermanently() {
        assertThatThrownBy(() -> resolver.resolveString("{{input.nope}}", context))
                .isInstanceOf(StepFailureException.class)
                .hasMessageContaining("input.nope");
    }

    private static JsonNode json(String text) {
        try {
            return JSON.readTree(text);
        } catch (Exception e) {
            throw new IllegalArgumentException(e);
        }
    }
}
