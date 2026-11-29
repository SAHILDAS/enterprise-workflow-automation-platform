package com.sahildas.workflow.platform.security;

/**
 * OAuth2 scopes understood by the platform. Spring Security exposes a JWT {@code scope} claim
 * value {@code x} as authority {@code SCOPE_x}.
 */
public final class Scopes {

    public static final String WORKFLOWS_READ = "SCOPE_workflows:read";
    public static final String WORKFLOWS_WRITE = "SCOPE_workflows:write";
    public static final String EXECUTIONS_READ = "SCOPE_executions:read";
    public static final String EXECUTIONS_WRITE = "SCOPE_executions:write";
    public static final String APPROVALS_DECIDE = "SCOPE_approvals:decide";
    public static final String ADMIN = "SCOPE_admin";

    private Scopes() {
    }
}
