package com.sahildas.workflow.executionservice.engine;

import com.sahildas.workflow.executionservice.config.EngineProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.InetAddress;
import java.net.URI;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EgressGuardTest {

    @ParameterizedTest
    @ValueSource(strings = {"127.0.0.1", "10.1.2.3", "172.16.0.1", "192.168.1.1", "169.254.169.254",
            "100.64.0.1", "0.0.0.0", "::1", "fd00::1", "fe80::1", "::ffff:10.0.0.1"})
    void blocksInternalAddresses(String ip) throws Exception {
        EgressGuard guard = new EgressGuard(new EngineProperties(), host -> new InetAddress[]{InetAddress.getByName(ip)});
        assertThatThrownBy(() -> guard.check(URI.create("http://target.example/")))
                .isInstanceOf(StepFailureException.class)
                .hasMessageContaining("private or internal");
    }

    @Test
    void allowsPublicAddresses() throws Exception {
        EgressGuard guard = new EgressGuard(new EngineProperties(),
                host -> new InetAddress[]{InetAddress.getByName("93.184.216.34")});
        assertThatCode(() -> guard.check(URI.create("https://example.com/api"))).doesNotThrowAnyException();
    }

    @Test
    void rejectsOtherSchemesAndEmbeddedCredentials() {
        EgressGuard guard = new EgressGuard(new EngineProperties(), host -> new InetAddress[0]);
        assertThatThrownBy(() -> guard.check(URI.create("file:///etc/passwd"))).isInstanceOf(StepFailureException.class);
        assertThatThrownBy(() -> guard.check(URI.create("gopher://example.com"))).isInstanceOf(StepFailureException.class);
        assertThatThrownBy(() -> guard.check(URI.create("https://user:pw@example.com"))).isInstanceOf(StepFailureException.class);
    }

    @Test
    void allowListAndDenyList() throws Exception {
        EngineProperties properties = new EngineProperties();
        properties.getHttp().setAllowedHosts(List.of("internal.billing"));
        properties.getHttp().setDeniedHosts(List.of("evil.example"));
        EgressGuard guard = new EgressGuard(properties, host -> new InetAddress[]{InetAddress.getByName("10.0.0.5")});

        assertThatCode(() -> guard.check(URI.create("http://internal.billing/charge"))).doesNotThrowAnyException();
        assertThatThrownBy(() -> guard.check(URI.create("https://evil.example/"))).hasMessageContaining("blocked");
    }
}
