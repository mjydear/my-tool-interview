package com.myinterview.integration;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import com.myinterview.config.IntegrationProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

@Service
@ConditionalOnProperty(prefix = "app.integrations", name = "elasticsearch-enabled", havingValue = "true")
public class ElasticsearchVectorIndexService implements VectorIndexService {
    private final ElasticsearchClient client;
    private final IntegrationProperties properties;
    public ElasticsearchVectorIndexService(ElasticsearchClient client, IntegrationProperties properties) { this.client = client; this.properties = properties; }
    @Override public void upsert(String type, String id, String text, Map<String, Object> metadata) {
        try {
            Map<String, Object> doc = new HashMap<>(metadata == null ? Map.of() : metadata);
            doc.put("type", type); doc.put("text", text);
            client.index(r -> r.index(properties.getElasticsearchIndex()).id(type + ":" + id).document(doc));
        } catch (IOException ignored) { }
    }
    @Override public void delete(String type, String id) {
        try { client.delete(r -> r.index(properties.getElasticsearchIndex()).id(type + ":" + id)); } catch (IOException ignored) { }
    }
}
