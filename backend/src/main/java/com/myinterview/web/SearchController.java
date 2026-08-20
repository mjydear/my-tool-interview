package com.myinterview.web;

import com.myinterview.domain.Models;
import com.myinterview.integration.VectorIndexService;
import com.myinterview.service.TechKnowledgeService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Combined search: approved public questions via Elasticsearch, technology knowledge via MySQL. */
@RestController
@RequestMapping("/api/search")
public class SearchController {
    private final VectorIndexService index;
    private final TechKnowledgeService knowledge;

    public SearchController(VectorIndexService index, TechKnowledgeService knowledge) {
        this.index = index;
        this.knowledge = knowledge;
    }

    @GetMapping
    public Map<String, Object> search(@RequestParam(defaultValue = "") String q,
                                      @RequestParam(defaultValue = "10") int limit) {
        String query = q == null ? "" : q.trim();
        int capped = Math.max(1, Math.min(limit, 50));
        List<Map<String, Object>> questions = new ArrayList<>();
        if (!query.isBlank()) {
            for (Map<String, Object> hit : index.search("question", query, capped)) {
                Map<String, Object> entry = new LinkedHashMap<>();
                entry.put("id", hit.get("_id"));
                entry.put("title", hit.get("title") != null ? hit.get("title") : hit.get("text"));
                entry.put("difficulty", hit.get("difficulty"));
                entry.put("score", hit.get("_score"));
                questions.add(entry);
            }
        }
        List<Models.TechKnowledge> knowledgeResults = knowledge.search(query, capped);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("questions", questions);
        result.put("knowledge", knowledgeResults);
        return result;
    }
}
