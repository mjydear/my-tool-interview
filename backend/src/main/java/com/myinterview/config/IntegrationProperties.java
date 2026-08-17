package com.myinterview.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Optional infrastructure integrations. Every integration can be disabled for local/demo mode. */
@ConfigurationProperties(prefix = "app.integrations")
public class IntegrationProperties {
    private boolean enabled = false;
    private boolean deepseekEnabled = false;
    private String deepseekBaseUrl = "https://api.deepseek.com";
    private String deepseekApiKey = "";
    private String deepseekModel = "deepseek-chat";
    private boolean kafkaEnabled = false;
    private String kafkaTopic = "interview-assistant.events";
    private boolean elasticsearchEnabled = false;
    private String elasticsearchUrl = "http://localhost:9200";
    private String elasticsearchIndex = "interview-content";

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public boolean isDeepseekEnabled() { return deepseekEnabled; }
    public void setDeepseekEnabled(boolean value) { this.deepseekEnabled = value; }
    public String getDeepseekBaseUrl() { return deepseekBaseUrl; }
    public void setDeepseekBaseUrl(String value) { this.deepseekBaseUrl = value; }
    public String getDeepseekApiKey() { return deepseekApiKey; }
    public void setDeepseekApiKey(String value) { this.deepseekApiKey = value; }
    public String getDeepseekModel() { return deepseekModel; }
    public void setDeepseekModel(String value) { this.deepseekModel = value; }
    public boolean isKafkaEnabled() { return kafkaEnabled; }
    public void setKafkaEnabled(boolean value) { this.kafkaEnabled = value; }
    public String getKafkaTopic() { return kafkaTopic; }
    public void setKafkaTopic(String value) { this.kafkaTopic = value; }
    public boolean isElasticsearchEnabled() { return elasticsearchEnabled; }
    public void setElasticsearchEnabled(boolean value) { this.elasticsearchEnabled = value; }
    public String getElasticsearchUrl() { return elasticsearchUrl; }
    public void setElasticsearchUrl(String value) { this.elasticsearchUrl = value; }
    public String getElasticsearchIndex() { return elasticsearchIndex; }
    public void setElasticsearchIndex(String value) { this.elasticsearchIndex = value; }
}
