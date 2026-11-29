package com.sahildas.workflow.platform.security;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class JwtAuthoritiesConverterTest {

    private static Jwt jwt(Map<String, Object> claims) {
        Jwt.Builder builder = Jwt.withTokenValue("t").header("alg", "none").issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60)).subject("u1");
        claims.forEach(builder::claim);
        return builder.build();
    }

    @Test
    void combinesScopesAndNestedRoles() {
        var authorities = new JwtAuthoritiesConverter("realm_access.roles").convert(jwt(Map.of(
                "scope", "openid workflows:read",
                "realm_access", Map.of("roles", List.of("approvals:decide", "admin")))));

        assertThat(authorities).extracting(GrantedAuthority::getAuthority)
                .containsExactlyInAnyOrder("SCOPE_openid", "SCOPE_workflows:read", "SCOPE_approvals:decide", "SCOPE_admin");
    }

    @Test
    void ignoresMissingOrMalformedRoleClaims() {
        var converter = new JwtAuthoritiesConverter("realm_access.roles");
        assertThat(converter.convert(jwt(Map.of("scope", "a")))).hasSize(1);
        assertThat(converter.convert(jwt(Map.of("realm_access", "oops")))).isEmpty();
        assertThat(new JwtAuthoritiesConverter("").convert(jwt(Map.of("roles", List.of("x"))))).isEmpty();
    }
}
