package com.sahildas.workflow.workflowservice.validation;

import com.fasterxml.jackson.databind.JsonNode;
import com.sahildas.workflow.contracts.definition.Branch;
import com.sahildas.workflow.contracts.definition.RetryPolicy;
import com.sahildas.workflow.contracts.definition.StepDefinition;
import com.sahildas.workflow.contracts.definition.StepType;
import com.sahildas.workflow.platform.error.FieldProblem;
import org.springframework.expression.ParseException;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Decides whether a set of steps is a runnable workflow. Problems are reported with field paths
 * such as {@code steps[2].config.url} so the UI can point at the exact input.
 *
 * <p>Rules: at least one step; unique keys; every {@code next} and branch target exists;
 * every step reachable from the first; no cycles; valid per-type config. Step config reference:
 * docs/architecture/step-types.md.
 */
@Component
public class DefinitionValidator {

    public static final int MAX_STEPS = 100;
    public static final int MAX_TIMEOUT_SECONDS = 300;
    public static final Duration MAX_WAIT = Duration.ofDays(30);
    public static final int MAX_EXPRESSION_LENGTH = 500;

    private static final Pattern KEY = Pattern.compile("^[a-z][a-z0-9_-]{0,63}$");
    private static final Set<String> HTTP_METHODS = Set.of("GET", "POST", "PUT", "PATCH", "DELETE");
    private static final Set<String> NOTIFICATION_CHANNELS = Set.of("LOG", "WEBHOOK");

    private final SpelExpressionParser parser = new SpelExpressionParser();

    public List<FieldProblem> validate(List<StepDefinition> steps) {
        List<FieldProblem> problems = new ArrayList<>();
        if (steps == null || steps.isEmpty()) {
            problems.add(new FieldProblem("steps", "a workflow needs at least one step"));
            return problems;
        }
        if (steps.size() > MAX_STEPS) {
            problems.add(new FieldProblem("steps", "at most " + MAX_STEPS + " steps are allowed"));
        }

        Map<String, Integer> indexByKey = new HashMap<>();
        for (int i = 0; i < steps.size(); i++) {
            StepDefinition step = steps.get(i);
            String path = "steps[" + i + "]";
            if (step.key() == null || !KEY.matcher(step.key()).matches()) {
                problems.add(new FieldProblem(path + ".key", "must match " + KEY.pattern()));
            } else if (indexByKey.putIfAbsent(step.key(), i) != null) {
                problems.add(new FieldProblem(path + ".key", "duplicate step key '" + step.key() + "'"));
            }
            if (step.name() == null || step.name().isBlank()) {
                problems.add(new FieldProblem(path + ".name", "is required"));
            }
            if (step.type() == null) {
                problems.add(new FieldProblem(path + ".type", "is required"));
            }
        }

        for (int i = 0; i < steps.size(); i++) {
            StepDefinition step = steps.get(i);
            String path = "steps[" + i + "]";
            validateTargets(step, path, indexByKey, problems);
            validateRetryAndTimeout(step, path, problems);
            if (step.type() != null) {
                validateConfig(step, path, problems);
            }
        }

        if (problems.isEmpty()) {
            validateGraph(steps, indexByKey, problems);
        }
        return problems;
    }

    private void validateTargets(StepDefinition step, String path, Map<String, Integer> keys,
                                 List<FieldProblem> problems) {
        if (step.next() != null) {
            if (!keys.containsKey(step.next())) {
                problems.add(new FieldProblem(path + ".next", "unknown step '" + step.next() + "'"));
            } else if (step.next().equals(step.key())) {
                problems.add(new FieldProblem(path + ".next", "a step cannot continue to itself"));
            }
        }
        if (step.type() != StepType.CONDITION) {
            if (!step.branches().isEmpty()) {
                problems.add(new FieldProblem(path + ".branches", "only CONDITION steps can have branches"));
            }
            return;
        }
        if (step.branches().isEmpty()) {
            problems.add(new FieldProblem(path + ".branches", "a CONDITION step needs at least one branch"));
        }
        for (int b = 0; b < step.branches().size(); b++) {
            Branch branch = step.branches().get(b);
            String branchPath = path + ".branches[" + b + "]";
            if (branch == null) {
                problems.add(new FieldProblem(branchPath, "is required"));
                continue;
            }
            validateExpression(branch.when(), branchPath + ".when", problems);
            if (branch.next() == null || !keys.containsKey(branch.next())) {
                problems.add(new FieldProblem(branchPath + ".next", "unknown step '" + branch.next() + "'"));
            } else if (branch.next().equals(step.key())) {
                problems.add(new FieldProblem(branchPath + ".next", "a step cannot branch to itself"));
            }
        }
    }

    private void validateExpression(String expression, String path, List<FieldProblem> problems) {
        if (expression == null || expression.isBlank()) {
            problems.add(new FieldProblem(path, "is required"));
            return;
        }
        if (expression.length() > MAX_EXPRESSION_LENGTH) {
            problems.add(new FieldProblem(path, "must be at most " + MAX_EXPRESSION_LENGTH + " characters"));
            return;
        }
        try {
            parser.parseExpression(expression);
        } catch (ParseException ex) {
            problems.add(new FieldProblem(path, "invalid expression: " + ex.getSimpleMessage()));
        }
    }

    private void validateRetryAndTimeout(StepDefinition step, String path, List<FieldProblem> problems) {
        RetryPolicy retry = step.retryPolicy();
        if (retry != null) {
            if (retry.maxAttempts() != null
                    && (retry.maxAttempts() < 1 || retry.maxAttempts() > RetryPolicy.MAX_ATTEMPTS_LIMIT)) {
                problems.add(new FieldProblem(path + ".retryPolicy.maxAttempts",
                        "must be between 1 and " + RetryPolicy.MAX_ATTEMPTS_LIMIT));
            }
            checkDelay(retry.initialDelayMs(), path + ".retryPolicy.initialDelayMs", problems);
            checkDelay(retry.maxDelayMs(), path + ".retryPolicy.maxDelayMs", problems);
            if (retry.multiplier() != null && (retry.multiplier() < 1.0 || retry.multiplier() > 10.0)) {
                problems.add(new FieldProblem(path + ".retryPolicy.multiplier", "must be between 1 and 10"));
            }
        }
        if (step.timeoutSeconds() != null
                && (step.timeoutSeconds() < 1 || step.timeoutSeconds() > MAX_TIMEOUT_SECONDS)) {
            problems.add(new FieldProblem(path + ".timeoutSeconds", "must be between 1 and " + MAX_TIMEOUT_SECONDS));
        }
    }

    private static void checkDelay(Long value, String path, List<FieldProblem> problems) {
        if (value != null && (value < 0 || value > RetryPolicy.MAX_DELAY_LIMIT_MS)) {
            problems.add(new FieldProblem(path, "must be between 0 and " + RetryPolicy.MAX_DELAY_LIMIT_MS));
        }
    }

    private void validateConfig(StepDefinition step, String path, List<FieldProblem> problems) {
        JsonNode config = step.config();
        String cfg = path + ".config";
        if (config != null && !config.isNull() && !config.isObject()) {
            problems.add(new FieldProblem(cfg, "must be a JSON object"));
            return;
        }
        switch (step.type()) {
            case HTTP -> validateHttp(config, cfg, problems);
            case DELAY -> requireDuration(config, "duration", cfg, true, problems);
            case APPROVAL -> validateApproval(config, cfg, problems);
            case NOTIFICATION -> validateNotification(config, cfg, problems);
            case CONDITION -> { /* branches carry the logic */ }
        }
    }

    private void validateHttp(JsonNode config, String cfg, List<FieldProblem> problems) {
        String method = text(config, "method");
        if (method != null && !HTTP_METHODS.contains(method.toUpperCase())) {
            problems.add(new FieldProblem(cfg + ".method", "must be one of " + HTTP_METHODS));
        }
        validateUrl(text(config, "url"), cfg + ".url", problems);
        JsonNode headers = field(config, "headers");
        if (headers != null) {
            if (!headers.isObject()) {
                problems.add(new FieldProblem(cfg + ".headers", "must be an object of string values"));
            } else {
                for (Iterator<Map.Entry<String, JsonNode>> it = headers.fields(); it.hasNext(); ) {
                    Map.Entry<String, JsonNode> header = it.next();
                    if (!header.getValue().isTextual()) {
                        problems.add(new FieldProblem(cfg + ".headers." + header.getKey(), "must be a string"));
                    }
                }
            }
        }
        JsonNode statuses = field(config, "successStatuses");
        if (statuses != null) {
            if (!statuses.isArray() || statuses.isEmpty()) {
                problems.add(new FieldProblem(cfg + ".successStatuses", "must be a non-empty array of status codes"));
            } else {
                for (JsonNode status : statuses) {
                    if (!status.canConvertToInt() || status.asInt() < 100 || status.asInt() > 599) {
                        problems.add(new FieldProblem(cfg + ".successStatuses", "contains an invalid status code"));
                        break;
                    }
                }
            }
        }
    }

    private void validateApproval(JsonNode config, String cfg, List<FieldProblem> problems) {
        JsonNode assignees = field(config, "assignees");
        if (assignees != null) {
            boolean valid = assignees.isArray();
            if (valid) {
                for (JsonNode assignee : assignees) {
                    valid &= assignee.isTextual() && !assignee.asText().isBlank();
                }
            }
            if (!valid) {
                problems.add(new FieldProblem(cfg + ".assignees", "must be an array of user names"));
            }
        }
        requireDuration(config, "expiresAfter", cfg, false, problems);
        requireOneOf(config, "onExpiry", Set.of("APPROVE", "REJECT"), cfg, problems);
        requireOneOf(config, "rejectAction", Set.of("FAIL", "CONTINUE"), cfg, problems);
        String instructions = text(config, "instructions");
        if (instructions != null && instructions.length() > 2000) {
            problems.add(new FieldProblem(cfg + ".instructions", "must be at most 2000 characters"));
        }
    }

    private void validateNotification(JsonNode config, String cfg, List<FieldProblem> problems) {
        String channel = text(config, "channel");
        if (channel != null && !NOTIFICATION_CHANNELS.contains(channel.toUpperCase())) {
            problems.add(new FieldProblem(cfg + ".channel", "must be one of " + NOTIFICATION_CHANNELS));
        }
        String message = text(config, "message");
        if (message == null || message.isBlank()) {
            problems.add(new FieldProblem(cfg + ".message", "is required"));
        }
        if ("WEBHOOK".equalsIgnoreCase(channel)) {
            validateUrl(text(config, "url"), cfg + ".url", problems);
        }
    }

    private static void validateUrl(String url, String path, List<FieldProblem> problems) {
        if (url == null || url.isBlank()) {
            problems.add(new FieldProblem(path, "is required"));
        } else if (!(url.startsWith("http://") || url.startsWith("https://") || url.startsWith("{{"))) {
            problems.add(new FieldProblem(path, "must be an absolute http(s) URL"));
        }
    }

    private static void requireDuration(JsonNode config, String name, String cfg, boolean required,
                                        List<FieldProblem> problems) {
        String value = text(config, name);
        String path = cfg + "." + name;
        if (value == null) {
            if (required) {
                problems.add(new FieldProblem(path, "is required (ISO-8601, e.g. PT10M)"));
            }
            return;
        }
        try {
            Duration duration = Duration.parse(value);
            if (duration.isNegative() || duration.isZero() || duration.compareTo(MAX_WAIT) > 0) {
                problems.add(new FieldProblem(path, "must be between 1 second and 30 days"));
            }
        } catch (DateTimeParseException ex) {
            problems.add(new FieldProblem(path, "must be an ISO-8601 duration such as PT10M or P1D"));
        }
    }

    private static void requireOneOf(JsonNode config, String name, Set<String> allowed, String cfg,
                                     List<FieldProblem> problems) {
        String value = text(config, name);
        if (value != null && !allowed.contains(value.toUpperCase())) {
            problems.add(new FieldProblem(cfg + "." + name, "must be one of " + allowed));
        }
    }

    /** Every step must be reachable from the first, and the step graph must be acyclic. */
    private static void validateGraph(List<StepDefinition> steps, Map<String, Integer> indexByKey,
                                      List<FieldProblem> problems) {
        Map<String, List<String>> edges = new HashMap<>();
        for (StepDefinition step : steps) {
            Set<String> targets = new LinkedHashSet<>();
            if (step.next() != null) {
                targets.add(step.next());
            }
            step.branches().forEach(b -> targets.add(b.next()));
            edges.put(step.key(), List.copyOf(targets));
        }

        Set<String> visited = new HashSet<>();
        Set<String> onPath = new HashSet<>();
        String cycleAt = findCycle(steps.getFirst().key(), edges, visited, onPath);
        if (cycleAt != null) {
            problems.add(new FieldProblem("steps[" + indexByKey.get(cycleAt) + "].next",
                    "creates a cycle back to step '" + cycleAt + "'; loops are not supported"));
            return;
        }
        for (StepDefinition step : steps) {
            if (!visited.contains(step.key())) {
                problems.add(new FieldProblem("steps[" + indexByKey.get(step.key()) + "]",
                        "step '" + step.key() + "' can never run: no step leads to it"));
            }
        }
    }

    private static String findCycle(String key, Map<String, List<String>> edges, Set<String> visited,
                                    Set<String> onPath) {
        if (onPath.contains(key)) {
            return key;
        }
        if (!visited.add(key)) {
            return null;
        }
        onPath.add(key);
        for (String target : edges.getOrDefault(key, List.of())) {
            String cycle = findCycle(target, edges, visited, onPath);
            if (cycle != null) {
                return cycle;
            }
        }
        onPath.remove(key);
        return null;
    }

    private static JsonNode field(JsonNode config, String name) {
        if (config == null || config.isNull()) {
            return null;
        }
        JsonNode value = config.get(name);
        return value == null || value.isNull() ? null : value;
    }

    private static String text(JsonNode config, String name) {
        JsonNode value = field(config, name);
        return value == null ? null : value.asText();
    }
}
