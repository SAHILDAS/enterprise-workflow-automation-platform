package com.sahildas.workflow.executionservice.engine.handlers;

import com.fasterxml.jackson.databind.JsonNode;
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
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Config: {@code method} (default GET), {@code url}, {@code headers}, {@code body},
 * {@code successStatuses} (default any 2xx). Templates are resolved in url, headers and body.
 * Output: {@code {status, body}}; a JSON response body is parsed.
 *
 * <p>Timeouts, network errors, 429 and 5xx are retried; other statuses fail immediately.
 * Every attempt carries an {@code Idempotency-Key} header so the target can deduplicate.
 */
@Component
public class HttpStepHandler implements StepHandler {

    private static final int MAX_TEXT_OUTPUT = 65_536;

    private final OutboundHttpClient http;
    private final TemplateResolver templates;
    private final ObjectMapper objectMapper;
    private final Duration defaultTimeout;

    public HttpStepHandler(OutboundHttpClient http, TemplateResolver templates, ObjectMapper objectMapper,
                           EngineProperties properties) {
        this.http = http;
        this.templates = templates;
        this.objectMapper = objectMapper;
        this.defaultTimeout = properties.getHttp().getDefaultTimeout();
    }

    @Override
    public StepType type() {
        return StepType.HTTP;
    }

    @Override
    public StepResult execute(StepContext context) {
        JsonNode config = context.config();
        JsonNode runContext = context.runContext();
        String method = Config.upper(config, "method", "GET");
        URI uri = toUri(templates.resolveString(Config.required(config, "url"), runContext));

        Map<String, String> headers = new LinkedHashMap<>();
        if (config != null && config.has("headers")) {
            JsonNode resolved = templates.resolve(config.get("headers"), runContext);
            for (Iterator<Map.Entry<String, JsonNode>> it = resolved.fields(); it.hasNext(); ) {
                Map.Entry<String, JsonNode> header = it.next();
                headers.put(header.getKey(), header.getValue().asText());
            }
        }
        headers.putIfAbsent("Idempotency-Key", context.idempotencyKey());
        headers.putIfAbsent("User-Agent", "workflow-platform-engine/1.0");

        byte[] body = null;
        if (config != null && config.hasNonNull("body")) {
            JsonNode resolvedBody = templates.resolve(config.get("body"), runContext);
            if (resolvedBody.isTextual()) {
                body = resolvedBody.asText().getBytes(StandardCharsets.UTF_8);
                headers.putIfAbsent("Content-Type", "text/plain; charset=utf-8");
            } else {
                body = resolvedBody.toString().getBytes(StandardCharsets.UTF_8);
                headers.putIfAbsent("Content-Type", "application/json");
            }
        }

        Duration timeout = context.step().timeoutSeconds() != null
                ? Duration.ofSeconds(context.step().timeoutSeconds()) : defaultTimeout;
        OutboundHttpClient.Response response = http.send(method, uri, headers, body, timeout);

        ObjectNode output = objectMapper.createObjectNode();
        output.put("status", response.status());
        output.set("body", parseBody(response));

        if (successStatuses(config).contains(response.status())
                || (!hasCustomStatuses(config) && response.status() >= 200 && response.status() < 300)) {
            return StepResult.Success.of(output);
        }
        boolean retryable = response.status() == 429 || response.status() >= 500;
        return new StepResult.Failure(method + " " + uri.getHost() + uri.getPath() + " returned HTTP "
                + response.status(), retryable);
    }

    private JsonNode parseBody(OutboundHttpClient.Response response) {
        if (response.body().length == 0) {
            return objectMapper.nullNode();
        }
        if (response.isJson()) {
            try {
                return objectMapper.readTree(response.body());
            } catch (Exception ignored) {
                // fall through to text
            }
        }
        String text = new String(response.body(), StandardCharsets.UTF_8);
        return objectMapper.getNodeFactory().textNode(text.length() > MAX_TEXT_OUTPUT ? text.substring(0, MAX_TEXT_OUTPUT) : text);
    }

    private static boolean hasCustomStatuses(JsonNode config) {
        return config != null && config.has("successStatuses") && config.get("successStatuses").isArray();
    }

    private static Set<Integer> successStatuses(JsonNode config) {
        Set<Integer> statuses = new HashSet<>();
        if (hasCustomStatuses(config)) {
            config.get("successStatuses").forEach(s -> statuses.add(s.asInt()));
        }
        return statuses;
    }

    private static URI toUri(String url) {
        try {
            return new URI(url);
        } catch (URISyntaxException e) {
            throw StepFailureException.permanent("Invalid URL '" + url + "': " + e.getReason());
        }
    }
}
