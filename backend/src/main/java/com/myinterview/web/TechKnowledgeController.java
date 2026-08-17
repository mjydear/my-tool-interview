package com.myinterview.web;

import com.myinterview.domain.Models;
import com.myinterview.service.TechKnowledgeService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Public curriculum read API. Admin editing can be added without changing learner clients. */
@RestController
@RequestMapping("/api/knowledge")
public class TechKnowledgeController {
    private final TechKnowledgeService service;

    public TechKnowledgeController(TechKnowledgeService service) { this.service = service; }

    @GetMapping
    public List<Models.TechKnowledge> list() { return service.list(); }

    @GetMapping("/{slug}")
    public Models.TechKnowledge get(@PathVariable String slug) { return service.get(slug); }
}
