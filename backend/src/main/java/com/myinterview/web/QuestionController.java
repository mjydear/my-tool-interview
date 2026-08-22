package com.myinterview.web;

import com.myinterview.domain.Models;
import com.myinterview.service.QuestionService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.security.core.Authentication;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/questions")
public class QuestionController {
    private final QuestionService service;
    public QuestionController(QuestionService service) { this.service = service; }
    private Long uid(Authentication a) { return (Long) a.getPrincipal(); }

    public record CreateRequest(@NotBlank String title, String answer, String explanation,
                                String tags, String difficulty) { }

    public record UpdateRequest(@NotBlank String title, String answer, String explanation,
                                String tags, String difficulty) { }

    public record ReviewRequest(@NotBlank String status, String comment) { }

    @GetMapping public List<Models.Question> list(Authentication a) { return service.list(uid(a), true); }
    @PostMapping public Models.Question create(Authentication a, @Valid @RequestBody CreateRequest r) { return service.create(uid(a), r.title(), r.answer(), r.explanation(), r.tags(), r.difficulty()); }

    /** Multiple top-level Markdown blocks are imported as individual private drafts. */
    @PostMapping("/import") public List<Models.Question> importMarkdown(Authentication a, @RequestBody String markdown) { return service.importMarkdown(uid(a), markdown); }

    /** The original author retains edit rights; edits return the question to DRAFT. */
    @PutMapping("/{id}") public Models.Question update(Authentication a, @PathVariable Long id,
                                                          @Valid @RequestBody UpdateRequest r) {
        return service.update(id, uid(a), r.title(), r.answer(), r.explanation(), r.tags(), r.difficulty());
    }

    @PostMapping("/{id}/publish") public Models.Question publish(Authentication a, @PathVariable Long id) { return service.publish(id, uid(a)); }

    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/pending")
    public List<Models.Question> pending() { return service.listPending(); }

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/{id}/review")
    public Models.Question review(@PathVariable Long id, @Valid @RequestBody ReviewRequest r) {
        return service.review(id, r.status(), r.comment());
    }

    /** Re-indexes every approved public question (after enabling search or an outage). */
    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping("/reindex")
    public java.util.Map<String, Object> reindex() {
        return java.util.Map.of("indexed", service.reindexPublic());
    }
}
