package com.sahildas.workflow.platform.openapi;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("platform.api")
public class PlatformApiProperties {

    private String title = "Workflow Platform API";
    private String description = "";
    private String version = "v1";

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getVersion() {
        return version;
    }

    public void setVersion(String version) {
        this.version = version;
    }
}
