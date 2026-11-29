package com.sahildas.workflow.executionservice.engine;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.expression.AccessException;
import org.springframework.expression.EvaluationContext;
import org.springframework.expression.EvaluationException;
import org.springframework.expression.ParseException;
import org.springframework.expression.PropertyAccessor;
import org.springframework.expression.TypedValue;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.SimpleEvaluationContext;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Evaluates CONDITION branch expressions such as {@code input.amount > 1000 and
 * steps.check.output.status == 200} over the run context.
 *
 * <p>Uses SpEL's {@link SimpleEvaluationContext} with a read-only map accessor: expressions can
 * read values, compare and combine them, but cannot call methods, construct objects, reference
 * types ({@code T(...)}) or beans. Missing properties read as {@code null}.
 */
@Component
public class ConditionEvaluator {

    private static final TypeReference<Map<String, Object>> MAP = new TypeReference<>() {
    };

    private final SpelExpressionParser parser = new SpelExpressionParser();
    private final ObjectMapper objectMapper;

    public ConditionEvaluator(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public boolean evaluate(String expression, JsonNode context) {
        Map<String, Object> root = objectMapper.convertValue(context, MAP);
        EvaluationContext evaluationContext = SimpleEvaluationContext
                .forPropertyAccessors(new ReadOnlyMapAccessor())
                .withRootObject(root)
                .build();
        try {
            Object value = parser.parseExpression(expression).getValue(evaluationContext);
            if (value instanceof Boolean result) {
                return result;
            }
            throw StepFailureException.permanent("Condition '" + expression + "' must evaluate to true or false, got "
                    + (value == null ? "null" : value.getClass().getSimpleName()));
        } catch (ParseException | EvaluationException e) {
            throw StepFailureException.permanent("Cannot evaluate condition '" + expression + "': " + e.getMessage());
        }
    }

    static final class ReadOnlyMapAccessor implements PropertyAccessor {

        @Override
        public Class<?>[] getSpecificTargetClasses() {
            return new Class<?>[]{Map.class};
        }

        @Override
        public boolean canRead(EvaluationContext context, Object target, String name) {
            return target instanceof Map;
        }

        @Override
        public TypedValue read(EvaluationContext context, Object target, String name) throws AccessException {
            return new TypedValue(((Map<?, ?>) target).get(name));
        }

        @Override
        public boolean canWrite(EvaluationContext context, Object target, String name) {
            return false;
        }

        @Override
        public void write(EvaluationContext context, Object target, String name, Object newValue) throws AccessException {
            throw new AccessException("Run context is read-only");
        }
    }
}
