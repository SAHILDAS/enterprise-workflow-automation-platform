package com.sahildas.workflow.executionservice.engine;

import com.sahildas.workflow.executionservice.config.EngineProperties;
import org.springframework.stereotype.Component;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Stops workflow authors from using HTTP/webhook steps to reach internal infrastructure (SSRF):
 * loopback, private ranges, link-local (including the cloud metadata endpoint 169.254.169.254),
 * carrier-grade NAT and IPv6 unique-local addresses are blocked unless explicitly allowed.
 *
 * <p>Redirects are never followed by {@link OutboundHttpClient}, so a public URL cannot bounce
 * the request to a blocked one. DNS can still change between this check and the connection
 * (DNS rebinding); deployments that need a hard guarantee should also restrict egress at the
 * network layer.
 */
@Component
public class EgressGuard {

    private final boolean allowPrivate;
    private final Set<String> allowedHosts;
    private final Set<String> deniedHosts;
    private final Resolver resolver;

    @org.springframework.beans.factory.annotation.Autowired
    public EgressGuard(EngineProperties properties) {
        this(properties, InetAddress::getAllByName);
    }

    EgressGuard(EngineProperties properties, Resolver resolver) {
        this.allowPrivate = properties.getHttp().isAllowPrivateNetworks();
        this.allowedHosts = normalize(properties.getHttp().getAllowedHosts());
        this.deniedHosts = normalize(properties.getHttp().getDeniedHosts());
        this.resolver = resolver;
    }

    public void check(URI uri) {
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("http") && !scheme.equals("https")) {
            throw StepFailureException.permanent("Only http and https URLs are allowed, got '" + uri.getScheme() + "'");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw StepFailureException.permanent("URL has no host: " + uri);
        }
        if (uri.getUserInfo() != null) {
            throw StepFailureException.permanent("Credentials in URLs are not allowed; use a header instead");
        }
        String normalized = host.toLowerCase(Locale.ROOT);
        if (deniedHosts.contains(normalized)) {
            throw StepFailureException.permanent("Host '" + host + "' is blocked by configuration");
        }
        if (allowPrivate || allowedHosts.contains(normalized)) {
            return;
        }
        InetAddress[] addresses;
        try {
            addresses = resolver.resolve(host);
        } catch (UnknownHostException e) {
            throw StepFailureException.transientFailure("Cannot resolve host '" + host + "'");
        }
        for (InetAddress address : addresses) {
            if (isInternal(address)) {
                throw StepFailureException.permanent("Host '" + host + "' resolves to a private or internal address ("
                        + address.getHostAddress() + "); add it to platform.engine.http.allowed-hosts to allow it");
            }
        }
    }

    static boolean isInternal(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                || address.isSiteLocalAddress() || address.isMulticastAddress()) {
            return true;
        }
        byte[] bytes = address.getAddress();
        if (bytes.length == 4) {
            int first = bytes[0] & 0xFF;
            int second = bytes[1] & 0xFF;
            // 100.64.0.0/10 carrier-grade NAT, 0.0.0.0/8
            return (first == 100 && second >= 64 && second <= 127) || first == 0;
        }
        if (address instanceof Inet6Address) {
            // fc00::/7 unique local addresses
            if ((bytes[0] & 0xFE) == 0xFC) {
                return true;
            }
            // IPv4-mapped (::ffff:a.b.c.d): check the embedded IPv4 address
            boolean mapped = true;
            for (int i = 0; i < 10; i++) {
                mapped &= bytes[i] == 0;
            }
            if (mapped && (bytes[10] & 0xFF) == 0xFF && (bytes[11] & 0xFF) == 0xFF) {
                try {
                    return isInternal(InetAddress.getByAddress(new byte[]{bytes[12], bytes[13], bytes[14], bytes[15]}));
                } catch (UnknownHostException e) {
                    return true;
                }
            }
        }
        return false;
    }

    private static Set<String> normalize(java.util.List<String> hosts) {
        return hosts.stream().map(h -> h.trim().toLowerCase(Locale.ROOT)).filter(h -> !h.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }

    @FunctionalInterface
    interface Resolver {
        InetAddress[] resolve(String host) throws UnknownHostException;
    }
}
