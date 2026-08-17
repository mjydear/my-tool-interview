package com.myinterview.config;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.json.jackson.JacksonJsonpMapper;
import co.elastic.clients.transport.rest_client.RestClientTransport;
import org.apache.http.HttpHost;
import org.elasticsearch.client.RestClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class IntegrationConfig {
    @Bean
    @ConditionalOnProperty(prefix = "app.integrations", name = "elasticsearch-enabled", havingValue = "true")
    RestClient elasticsearchRestClient(IntegrationProperties properties) {
        return RestClient.builder(HttpHost.create(properties.getElasticsearchUrl())).build();
    }

    @Bean
    @ConditionalOnProperty(prefix = "app.integrations", name = "elasticsearch-enabled", havingValue = "true")
    ElasticsearchClient elasticsearchClient(RestClient restClient) {
        return new ElasticsearchClient(new RestClientTransport(restClient, new JacksonJsonpMapper()));
    }
}
