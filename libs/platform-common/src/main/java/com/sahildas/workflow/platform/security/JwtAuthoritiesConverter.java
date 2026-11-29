package com.sahildas.workflow.platform.security;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * Authorities from the standard {@code scope}/{@code scp} claim plus, optionally, from a roles
 * claim; both become {@code SCOPE_<name>}. Machine clients usually get scopes, people get roles.
 */
public class JwtAuthoritiesConverter implements Converter<Jwt, Collection<GrantedAuthority>> {

    private final JwtGrantedAuthoritiesConverter scopes = new JwtGrantedAuthoritiesConverter();
    private final String[] rolesPath;

    public JwtAuthoritiesConverter(String rolesClaim) {
        this.rolesPath = rolesClaim == null || rolesClaim.isBlank() ? new String[0] : rolesClaim.split("\\.");
    }

    @Override
    public Collection<GrantedAuthority> convert(Jwt jwt) {
        Collection<GrantedAuthority> authorities = new LinkedHashSet<>(scopes.convert(jwt));
        for (String role : roles(jwt)) {
            authorities.add(new SimpleGrantedAuthority("SCOPE_" + role));
        }
        return authorities;
    }

    private List<String> roles(Jwt jwt) {
        if (rolesPath.length == 0) {
            return List.of();
        }
        Object node = jwt.getClaims();
        for (String segment : rolesPath) {
            if (!(node instanceof Map<?, ?> map)) {
                return List.of();
            }
            node = map.get(segment);
        }
        List<String> roles = new ArrayList<>();
        if (node instanceof Collection<?> values) {
            values.forEach(v -> roles.add(String.valueOf(v)));
        } else if (node instanceof String value) {
            roles.addAll(List.of(value.split("[\\s,]+")));
        }
        return roles;
    }
}
