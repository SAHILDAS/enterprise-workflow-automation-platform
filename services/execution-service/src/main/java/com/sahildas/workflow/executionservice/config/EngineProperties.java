package com.sahildas.workflow.executionservice.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.InetAddress;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@ConfigurationProperties("platform.engine")
public class EngineProperties {

    /** Turn the step scheduler off (e.g. for an API-only replica). */
    private boolean enabled = true;

    /** Identifies this instance in step leases. */
    private String workerId = defaultWorkerId();

    private Duration pollInterval = Duration.ofSeconds(1);

    /** Max steps claimed per poll. */
    private int batchSize = 20;

    /** Max steps running at once on this instance. */
    private int maxConcurrency = 32;

    /** How long a claimed step is reserved; it is retried if the worker dies. */
    private Duration lease = Duration.ofMinutes(5);

    /** Runs still active after this long are marked TIMED_OUT. */
    private Duration executionTimeout = Duration.ofDays(7);

    private Duration maintenanceInterval = Duration.ofSeconds(30);

    private final Http http = new Http();

    public static class Http {

        /** Allow HTTP/webhook steps to reach private, loopback and link-local addresses. */
        private boolean allowPrivateNetworks = false;

        /** Host names that are always allowed, even if they resolve to a private address. */
        private List<String> allowedHosts = new ArrayList<>();

        /** Host names that are never allowed. */
        private List<String> deniedHosts = new ArrayList<>();

        private Duration connectTimeout = Duration.ofSeconds(5);

        private Duration defaultTimeout = Duration.ofSeconds(30);

        private int maxResponseBytes = 1_048_576;

        public boolean isAllowPrivateNetworks() {
            return allowPrivateNetworks;
        }

        public void setAllowPrivateNetworks(boolean allowPrivateNetworks) {
            this.allowPrivateNetworks = allowPrivateNetworks;
        }

        public List<String> getAllowedHosts() {
            return allowedHosts;
        }

        public void setAllowedHosts(List<String> allowedHosts) {
            this.allowedHosts = allowedHosts;
        }

        public List<String> getDeniedHosts() {
            return deniedHosts;
        }

        public void setDeniedHosts(List<String> deniedHosts) {
            this.deniedHosts = deniedHosts;
        }

        public Duration getConnectTimeout() {
            return connectTimeout;
        }

        public void setConnectTimeout(Duration connectTimeout) {
            this.connectTimeout = connectTimeout;
        }

        public Duration getDefaultTimeout() {
            return defaultTimeout;
        }

        public void setDefaultTimeout(Duration defaultTimeout) {
            this.defaultTimeout = defaultTimeout;
        }

        public int getMaxResponseBytes() {
            return maxResponseBytes;
        }

        public void setMaxResponseBytes(int maxResponseBytes) {
            this.maxResponseBytes = maxResponseBytes;
        }
    }

    private static String defaultWorkerId() {
        String host;
        try {
            host = InetAddress.getLocalHost().getHostName();
        } catch (Exception e) {
            host = "worker";
        }
        String id = host + "-" + UUID.randomUUID().toString().substring(0, 8);
        return id.length() > 100 ? id.substring(0, 100) : id;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getWorkerId() {
        return workerId;
    }

    public void setWorkerId(String workerId) {
        this.workerId = workerId;
    }

    public Duration getPollInterval() {
        return pollInterval;
    }

    public void setPollInterval(Duration pollInterval) {
        this.pollInterval = pollInterval;
    }

    public int getBatchSize() {
        return batchSize;
    }

    public void setBatchSize(int batchSize) {
        this.batchSize = batchSize;
    }

    public int getMaxConcurrency() {
        return maxConcurrency;
    }

    public void setMaxConcurrency(int maxConcurrency) {
        this.maxConcurrency = maxConcurrency;
    }

    public Duration getLease() {
        return lease;
    }

    public void setLease(Duration lease) {
        this.lease = lease;
    }

    public Duration getExecutionTimeout() {
        return executionTimeout;
    }

    public void setExecutionTimeout(Duration executionTimeout) {
        this.executionTimeout = executionTimeout;
    }

    public Duration getMaintenanceInterval() {
        return maintenanceInterval;
    }

    public void setMaintenanceInterval(Duration maintenanceInterval) {
        this.maintenanceInterval = maintenanceInterval;
    }

    public Http getHttp() {
        return http;
    }
}
