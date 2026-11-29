package com.sahildas.workflow.platform.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

@ConfigurationProperties("platform.security")
public class PlatformSecurityProperties {

    /**
     * Require a valid JWT on API calls. Off by default so existing deployments keep working;
     * set SECURITY_ENABLED=true together with spring.security.oauth2.resourceserver.jwt.issuer-uri.
     */
    private boolean enabled = false;

    /** Browser origins allowed to call the API (the UI). Empty disables CORS. */
    private List<String> corsAllowedOrigins = new ArrayList<>();

    /** JWT claim holding the human-readable user name. */
    private String usernameClaim = "preferred_username";

    /**
     * Optional dotted path to a claim listing the user's roles (e.g. {@code realm_access.roles}
     * for Keycloak, {@code cognito:groups} for Cognito). A role named like a scope, e.g.
     * {@code workflows:write}, grants that scope, so permissions can be assigned per user.
     */
    private String rolesClaim = "";

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public List<String> getCorsAllowedOrigins() {
        return corsAllowedOrigins;
    }

    public void setCorsAllowedOrigins(List<String> corsAllowedOrigins) {
        this.corsAllowedOrigins = corsAllowedOrigins;
    }

    public String getRolesClaim() {
        return rolesClaim;
    }

    public void setRolesClaim(String rolesClaim) {
        this.rolesClaim = rolesClaim;
    }

    public String getUsernameClaim() {
        return usernameClaim;
    }

    public void setUsernameClaim(String usernameClaim) {
        this.usernameClaim = usernameClaim;
    }
}
