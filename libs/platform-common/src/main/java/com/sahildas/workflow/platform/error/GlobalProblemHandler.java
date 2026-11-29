package com.sahildas.workflow.platform.error;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.mapping.PropertyReferenceException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.Nullable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.net.URI;
import java.util.List;

/**
 * Turns every error into an RFC 9457 problem response with a stable {@code code},
 * plus {@code requestId}/{@code traceId} so a support engineer can find the matching logs.
 * Unexpected errors are logged with a stack trace and returned without internal detail.
 */
@RestControllerAdvice
public class GlobalProblemHandler extends ResponseEntityExceptionHandler {

    public static final String TYPE_PREFIX = "urn:problem:";

    private static final Logger log = LoggerFactory.getLogger(GlobalProblemHandler.class);

    @ExceptionHandler(PlatformException.class)
    public ResponseEntity<Object> handlePlatform(PlatformException ex, HttpServletRequest request) {
        ProblemDetail problem = problem(ex.status(), ex.code(), ex.title(), ex.getMessage(), request);
        if (ex instanceof UnprocessableEntityException unprocessable) {
            problem.setProperty("errors", unprocessable.errors());
        }
        if (ex.status().is5xxServerError()) {
            log.warn("Request failed: {} {}", ex.code(), ex.getMessage());
        }
        return ResponseEntity.status(ex.status()).body(problem);
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ResponseEntity<Object> handleOptimisticLock(OptimisticLockingFailureException ex, HttpServletRequest request) {
        return respond(HttpStatus.CONFLICT, "concurrent-modification", "Concurrent modification",
                "The resource was changed by another request. Reload it and try again.", request);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Object> handleDataIntegrity(DataIntegrityViolationException ex, HttpServletRequest request) {
        log.info("Data integrity violation: {}", ex.getMostSpecificCause().getMessage());
        return respond(HttpStatus.CONFLICT, "data-conflict", "Conflict",
                "The request conflicts with existing data.", request);
    }

    @ExceptionHandler(PropertyReferenceException.class)
    public ResponseEntity<Object> handleBadSort(PropertyReferenceException ex, HttpServletRequest request) {
        return respond(HttpStatus.BAD_REQUEST, "invalid-sort", "Invalid sort property",
                "Unknown property '" + ex.getPropertyName() + "'", request);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<Object> handleAccessDenied(AccessDeniedException ex, HttpServletRequest request) {
        return respond(HttpStatus.FORBIDDEN, "forbidden", "Forbidden",
                "You do not have permission to perform this action.", request);
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<Object> handleAuthentication(AuthenticationException ex, HttpServletRequest request) {
        return respond(HttpStatus.UNAUTHORIZED, "unauthenticated", "Unauthenticated",
                "Authentication is required.", request);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Object> handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Unhandled error on {} {}", request.getMethod(), request.getRequestURI(), ex);
        return respond(HttpStatus.INTERNAL_SERVER_ERROR, "internal-error", "Internal server error",
                "An unexpected error occurred. Quote the requestId when reporting this.", request);
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<FieldProblem> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(e -> new FieldProblem(e.getField(), e.getDefaultMessage()))
                .toList();
        ProblemDetail problem = problem(HttpStatus.BAD_REQUEST, "validation-failed", "Validation failed",
                errors.isEmpty() ? "Request is invalid" : errors.size() + " field(s) are invalid", servlet(request));
        problem.setProperty("errors", errors);
        return ResponseEntity.badRequest().headers(headers).body(problem);
    }

    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(
            HandlerMethodValidationException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<FieldProblem> errors = ex.getParameterValidationResults().stream()
                .flatMap(r -> r.getResolvableErrors().stream()
                        .map(e -> new FieldProblem(r.getMethodParameter().getParameterName(), e.getDefaultMessage())))
                .toList();
        ProblemDetail problem = problem(HttpStatus.BAD_REQUEST, "validation-failed", "Validation failed",
                errors.size() + " parameter(s) are invalid", servlet(request));
        problem.setProperty("errors", errors);
        return ResponseEntity.badRequest().headers(headers).body(problem);
    }

    /** Enriches the problems Spring MVC itself produces (400 bad JSON, 405, 415, ...). */
    @Override
    protected ResponseEntity<Object> createResponseEntity(
            @Nullable Object body, HttpHeaders headers, HttpStatusCode statusCode, WebRequest request) {
        if (body instanceof ProblemDetail problem) {
            if (problem.getType() == null || "about:blank".equals(problem.getType().toString())) {
                problem.setType(URI.create(TYPE_PREFIX + defaultCode(statusCode)));
                problem.setProperty("code", defaultCode(statusCode));
            }
            decorate(problem, servlet(request));
        }
        return super.createResponseEntity(body, headers, statusCode, request);
    }

    private ResponseEntity<Object> respond(HttpStatus status, String code, String title, String detail,
                                           HttpServletRequest request) {
        return ResponseEntity.status(status).body(problem(status, code, title, detail, request));
    }

    private static ProblemDetail problem(HttpStatusCode status, String code, String title, String detail,
                                         @Nullable HttpServletRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setType(URI.create(TYPE_PREFIX + code));
        problem.setTitle(title);
        problem.setProperty("code", code);
        decorate(problem, request);
        return problem;
    }

    private static void decorate(ProblemDetail problem, @Nullable HttpServletRequest request) {
        if (request != null && problem.getInstance() == null) {
            problem.setInstance(URI.create(request.getRequestURI()));
        }
        putIfPresent(problem, "requestId", MDC.get(com.sahildas.workflow.platform.web.RequestIdFilter.MDC_KEY));
        putIfPresent(problem, "traceId", MDC.get("traceId"));
    }

    private static void putIfPresent(ProblemDetail problem, String key, @Nullable String value) {
        if (value != null && !value.isBlank()) {
            problem.setProperty(key, value);
        }
    }

    private static String defaultCode(HttpStatusCode status) {
        HttpStatus resolved = HttpStatus.resolve(status.value());
        return resolved == null ? "http-" + status.value()
                : resolved.name().toLowerCase().replace('_', '-');
    }

    @Nullable
    private static HttpServletRequest servlet(WebRequest request) {
        return request instanceof ServletWebRequest swr ? swr.getRequest() : null;
    }
}
