package com.myinterview.web;

import com.myinterview.domain.Models;
import com.myinterview.service.InterviewService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/interviews")
public class InterviewController {
    private final InterviewService service;
    public InterviewController(InterviewService service) { this.service = service; }
    private Long uid(Authentication a) { return (Long) a.getPrincipal(); }
    public record StartRequest(String mode, String difficulty, int questionCount) {}
    public record AnswerRequest(int turnIndex, String answer) {}
    @GetMapping public List<Models.Interview> list(Authentication a) { return service.list(uid(a)); }
    /** questionCount is retained for old clients but is intentionally ignored: every session has ten questions. */
    @PostMapping public Models.Interview start(Authentication a, @RequestBody StartRequest r) { return service.start(uid(a), r.mode(), r.difficulty(), r.questionCount()); }
    /** Reload/resume one owned session. A deadline reached while away is settled by the server first. */
    @GetMapping("/{id}") public Models.Interview resume(Authentication a, @PathVariable Long id) { return service.resume(id, uid(a)); }
    @PostMapping("/{id}/answers") public Models.Interview answer(Authentication a, @PathVariable Long id, @RequestBody AnswerRequest r) { return service.answer(id, uid(a), r.turnIndex(), r.answer()); }
    @PostMapping("/{id}/finish") public Models.Interview finish(Authentication a, @PathVariable Long id) { return service.finish(id, uid(a)); }
    @PostMapping("/{id}/abandon") public Models.Interview abandon(Authentication a, @PathVariable Long id) { return service.abandon(id, uid(a)); }
}
