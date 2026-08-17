package com.myinterview.integration;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.Map;

@Service
@ConditionalOnProperty(prefix = "app.integrations", name = "elasticsearch-enabled", havingValue = "false", matchIfMissing = true)
public class NoopVectorIndexService implements VectorIndexService {
    @Override public void upsert(String type, String id, String text, Map<String, Object> metadata) { }
    @Override public void delete(String type, String id) { }
}
