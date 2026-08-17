package com.myinterview.integration;

import java.util.Map;

/** Abstraction for Elasticsearch/vector indexing; implementations are intentionally optional. */
public interface VectorIndexService {
    void upsert(String type, String id, String text, Map<String, Object> metadata);
    void delete(String type, String id);
}
