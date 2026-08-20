package com.myinterview.integration;

import java.util.List;
import java.util.Map;

/** Abstraction for Elasticsearch/vector indexing; implementations are intentionally optional. */
public interface VectorIndexService {
    void upsert(String type, String id, String text, Map<String, Object> metadata);
    void delete(String type, String id);

    /** Full-text search over indexed documents of one type; empty when the index is disabled. */
    List<Map<String, Object>> search(String type, String query, int limit);
}
