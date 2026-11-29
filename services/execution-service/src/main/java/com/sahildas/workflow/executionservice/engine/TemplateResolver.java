package com.sahildas.workflow.executionservice.engine;

import com.fasterxml.jackson.core.JsonPointer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Component;

import java.util.Iterator;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Replaces {@code {{path.to.value}}} placeholders in step config with values from the run
 * context, e.g. {@code {{input.orderId}}} or {@code {{steps.fetch.output.body.id}}}.
 *
 * <p>A string that is exactly one placeholder takes the value's JSON type (so a body can embed an
 * object); placeholders inside longer strings are interpolated as text. A placeholder that
 * points at nothing fails the step instead of silently sending an empty value.
 */
@Component
public class TemplateResolver {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{\\s*([A-Za-z0-9_.\\-]+)\\s*}}");

    public JsonNode resolve(JsonNode template, JsonNode context) {
        if (template == null || template.isNull()) {
            return template;
        }
        if (template.isTextual()) {
            return resolveText(template.asText(), context);
        }
        if (template.isObject()) {
            ObjectNode result = JsonNodeFactory.instance.objectNode();
            for (Iterator<Map.Entry<String, JsonNode>> it = template.fields(); it.hasNext(); ) {
                Map.Entry<String, JsonNode> field = it.next();
                result.set(field.getKey(), resolve(field.getValue(), context));
            }
            return result;
        }
        if (template.isArray()) {
            ArrayNode result = JsonNodeFactory.instance.arrayNode();
            template.forEach(item -> result.add(resolve(item, context)));
            return result;
        }
        return template;
    }

    public String resolveString(String template, JsonNode context) {
        JsonNode resolved = resolveText(template, context);
        return resolved.isTextual() ? resolved.asText() : resolved.toString();
    }

    private JsonNode resolveText(String text, JsonNode context) {
        Matcher whole = PLACEHOLDER.matcher(text);
        if (whole.matches()) {
            return lookup(whole.group(1), context).deepCopy();
        }
        Matcher matcher = PLACEHOLDER.matcher(text);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            JsonNode value = lookup(matcher.group(1), context);
            matcher.appendReplacement(out, Matcher.quoteReplacement(value.isTextual() ? value.asText() : value.toString()));
        }
        matcher.appendTail(out);
        return JsonNodeFactory.instance.textNode(out.toString());
    }

    private static JsonNode lookup(String path, JsonNode context) {
        JsonNode value = context.at(JsonPointer.compile("/" + path.replace(".", "/")));
        if (value.isMissingNode()) {
            throw StepFailureException.permanent("Template value {{" + path + "}} is not available in the run context");
        }
        return value;
    }
}
