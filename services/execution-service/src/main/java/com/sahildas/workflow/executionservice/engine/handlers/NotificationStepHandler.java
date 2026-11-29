package com.sahildas.workflow.executionservice.engine.handlers;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sahildas.workflow.contracts.definition.StepType;
import com.sahildas.workflow.executionservice.config.EngineProperties;
import com.sahildas.workflow.executionservice.engine.OutboundHttpClient;
import com.sahildas.workflow.executionservice.engine.StepContext;
import com.sahildas.workflow.executionservice.engine.StepFailureException;
import com.sahildas.workflow.executionservice.engine.StepHandler;
import com.sahildas.workflow.executionservice.engine.StepResult;
import com.sahildas.workflow.executionservice.engine.TemplateResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

/**
 * Config: {@code channel} (LOG|WEBHOOK, default LOG), {@code message} (templated), {@code url}
 * for WEBHOOK. Webhooks receive {@code {executionId, workflowId, stepKey, message}} as JSON
 * (works with Slack/Teams incoming-webhook relays and any HTTP endpoint).
 */
@Component
public class NotificationStepHandler implements StepHandler {

    private static final Logger log = LoggerFactory.getLogger(NotificationStepHandler.class);

    private final OutboundHttpClient http;
    private final TemplateResolver templates;
    private final ObjectMapper objectMapper;
    private final Duration defaultTimeout;

    public NotificationStepHandler(OutboundHttpClient http, TemplateResolver templates, ObjectMapper objectMapper,
                                   EngineProperties properties) {
        this.http = http;
        this.templates = templates;
        this.objectMapper = objectMapper;
        this.defaultTimeout = properties.getHttp().getDefaultTimeout();
    }

    @Override
    public StepType type() {
        return StepType.NOTIFICATION;
    }

    @Override
    public StepResult execute(StepContext context) {
        String channel = Config.upper(context.config(), "channel", "LOG");
        String message = templates.resolveString(Config.required(context.config(), "message"), context.runContext());
        ObjectNode output = objectMapper.createObjectNode().put("channel", channel).put("message", message);

        switch (channel) {
            case "LOG" -> log.info("Workflow notification [execution={}, step={}]: {}",
                    context.executionId(), context.step().key(), message);
            case "WEBHOOK" -> {
                URI uri = URI.create(templates.resolveString(Config.required(context.config(), "url"), context.runContext()));
                ObjectNode payload = objectMapper.createObjectNode()
                        .put("executionId", context.executionId().toString())
                        .put("workflowId", context.workflowId().toString())
                        .put("stepKey", context.step().key())
                        .put("message", message)
                        // Slack-compatible field
                        .put("text", message);
                Duration timeout = context.step().timeoutSeconds() != null
                        ? Duration.ofSeconds(context.step().timeoutSeconds()) : defaultTimeout;
                OutboundHttpClient.Response response = http.send("POST", uri,
                        Map.of("Content-Type", "application/json", "Idempotency-Key", context.idempotencyKey()),
                        payload.toString().getBytes(StandardCharsets.UTF_8), timeout);
                if (response.status() < 200 || response.status() >= 300) {
                    return new StepResult.Failure("Webhook returned HTTP " + response.status(),
                            response.status() == 429 || response.status() >= 500);
                }
                output.put("status", response.status());
            }
            default -> throw StepFailureException.permanent("Unknown notification channel '" + channel + "'");
        }
        return StepResult.Success.of(output);
    }
}
