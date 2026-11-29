package com.sahildas.workflow.executionservice.engine;

import com.sahildas.workflow.executionservice.config.EngineProperties;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The only way steps talk to the outside world. Applies the {@link EgressGuard}, never follows
 * redirects, enforces a timeout and caps the response size.
 */
@Component
public class OutboundHttpClient {

    /** Headers the engine controls; workflow authors cannot override them. */
    private static final Set<String> RESTRICTED_HEADERS = Set.of(
            "host", "content-length", "connection", "upgrade", "expect", "transfer-encoding");

    private final HttpClient client;
    private final EgressGuard guard;
    private final int maxResponseBytes;

    public OutboundHttpClient(EngineProperties properties, EgressGuard guard) {
        this.guard = guard;
        this.maxResponseBytes = properties.getHttp().getMaxResponseBytes();
        this.client = HttpClient.newBuilder()
                .connectTimeout(properties.getHttp().getConnectTimeout())
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    public Response send(String method, URI uri, Map<String, String> headers, byte[] body, Duration timeout) {
        guard.check(uri);
        HttpRequest.Builder request = HttpRequest.newBuilder(uri).timeout(timeout);
        headers.forEach((name, value) -> {
            if (!RESTRICTED_HEADERS.contains(name.toLowerCase())) {
                request.header(name, value);
            }
        });
        HttpRequest.BodyPublisher publisher = body == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofByteArray(body);
        request.method(method, publisher);
        try {
            HttpResponse<InputStream> response = client.send(request.build(), HttpResponse.BodyHandlers.ofInputStream());
            byte[] bytes;
            try (InputStream in = response.body()) {
                bytes = in.readNBytes(maxResponseBytes + 1);
            }
            if (bytes.length > maxResponseBytes) {
                throw StepFailureException.permanent("Response from " + uri.getHost() + " exceeds "
                        + maxResponseBytes + " bytes");
            }
            return new Response(response.statusCode(), response.headers().firstValue("Content-Type"), bytes);
        } catch (HttpTimeoutException e) {
            throw StepFailureException.transientFailure("Timed out after " + timeout.toSeconds() + "s calling " + uri.getHost());
        } catch (IOException e) {
            throw StepFailureException.transientFailure("Network error calling " + uri.getHost() + ": " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw StepFailureException.transientFailure("Interrupted while calling " + uri.getHost());
        }
    }

    public record Response(int status, Optional<String> contentType, byte[] body) {

        public boolean isJson() {
            return contentType.map(c -> c.toLowerCase().contains("json")).orElse(false);
        }
    }
}
