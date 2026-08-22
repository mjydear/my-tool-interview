package com.myinterview.integration;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import com.myinterview.config.IntegrationProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@ConditionalOnProperty(prefix = "app.integrations", name = "elasticsearch-enabled", havingValue = "true")
public class ElasticsearchVectorIndexService implements VectorIndexService {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(ElasticsearchVectorIndexService.class);
    private final ElasticsearchClient client;
    private final IntegrationProperties properties;
    public ElasticsearchVectorIndexService(ElasticsearchClient client, IntegrationProperties properties) { this.client = client; this.properties = properties; }
    @Override public void upsert(String type, String id, String text, Map<String, Object> metadata) {
        try {
            Map<String, Object> doc = new HashMap<>(metadata == null ? Map.of() : metadata);
            doc.put("type", type); doc.put("text", text);
            client.index(r -> r.index(properties.getElasticsearchIndex()).id(type + ":" + id).document(doc));
        } catch (IOException error) {
            log.warn("es upsert failed for type {} id {}", type, id, error);
        }
    }
    @Override public void delete(String type, String id) {
        try { client.delete(r -> r.index(properties.getElasticsearchIndex()).id(type + ":" + id)); }
        catch (IOException error) {
            log.warn("es delete failed for type {} id {}", type, id, error);
        }
        catch (co.elastic.clients.elasticsearch._types.ElasticsearchException error) {
            // Deleting from an index (or a document) that does not exist yet is a no-op:
            // a fresh deployment must not fail a question write just because the
            // index has never been created (the delete API does not auto-create).
            log.debug("es delete skipped: index or document not found for type {} id {}", type, id);
        }
    }

    /** BM25 full-text search on the indexed text field, filtered by document type. */
    @Override
    public List<Map<String, Object>> search(String type, String query, int limit) {
        try {
            var response = client.search(s -> s
                    .index(properties.getElasticsearchIndex())
                    .query(q -> q.bool(b -> b
                            .must(m -> m.match(mt -> mt.field("text").query(query)))
                            .filter(f -> f.term(t -> t.field("type").value(type)))))
                    .size(Math.max(1, Math.min(limit, 50))), Map.class);
            List<Map<String, Object>> hits = new ArrayList<>();
            for (var hit : response.hits().hits()) {
                if (hit.source() instanceof Map<?, ?> source) {
                    Map<String, Object> entry = new HashMap<>((Map<String, Object>) source);
                    entry.put("_id", hit.id());
                    entry.put("_score", hit.score());
                    hits.add(entry);
                }
            }
            return hits;
        } catch (IOException | RuntimeException error) {
            log.warn("es search failed", error);
            return List.of();
        }
    }
}
