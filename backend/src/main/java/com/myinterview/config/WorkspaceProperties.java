package com.myinterview.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Settings used to provision and connect to per-job workspace databases. */
@ConfigurationProperties(prefix = "app.workspace")
public class WorkspaceProperties {
    private boolean provisioningEnabled;
    private String adminUrl = "";
    private String adminUsername = "";
    private String adminPassword = "";
    private String databaseHost = "localhost";
    private int databasePort = 3306;
    private String databasePrefix = "interview_ws_";

    public boolean isProvisioningEnabled() { return provisioningEnabled; }
    public void setProvisioningEnabled(boolean provisioningEnabled) { this.provisioningEnabled = provisioningEnabled; }
    public String getAdminUrl() { return adminUrl; }
    public void setAdminUrl(String adminUrl) { this.adminUrl = adminUrl; }
    public String getAdminUsername() { return adminUsername; }
    public void setAdminUsername(String adminUsername) { this.adminUsername = adminUsername; }
    public String getAdminPassword() { return adminPassword; }
    public void setAdminPassword(String adminPassword) { this.adminPassword = adminPassword; }
    public String getDatabaseHost() { return databaseHost; }
    public void setDatabaseHost(String databaseHost) { this.databaseHost = databaseHost; }
    public int getDatabasePort() { return databasePort; }
    public void setDatabasePort(int databasePort) { this.databasePort = databasePort; }
    public String getDatabasePrefix() { return databasePrefix; }
    public void setDatabasePrefix(String databasePrefix) { this.databasePrefix = databasePrefix; }
}
