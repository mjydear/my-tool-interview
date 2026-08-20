package com.myinterview.integration;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

@Service
@ConditionalOnProperty(prefix = "app.integrations", name = "elasticsearch-enabled", havingValue = "false", matchIfMissing = true)
public class NoopVectorIndexService implements VectorIndexService {
    @Override public void upsert(String type, String id, String text, Map<String, Object> metadata) { }
    @Override public void delete(String type, String id) { }
    @Override public List<Map<String, Object>> search(String type, String query, int limit) { return List.of(); }
}
