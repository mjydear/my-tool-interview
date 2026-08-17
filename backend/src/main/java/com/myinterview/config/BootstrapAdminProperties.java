package com.myinterview.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Explicit, disabled-by-default production administrator bootstrap settings. */
@ConfigurationProperties(prefix = "app.bootstrap-admin")
public class BootstrapAdminProperties {
    private boolean enabled;
    private String email = "";
    private String password = "";

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }
}
