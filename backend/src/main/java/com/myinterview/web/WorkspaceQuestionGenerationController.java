package com.myinterview.web;

import com.myinterview.service.WorkspaceQuestionGenerationService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/workspaces/{workspaceId}/question-sets")
public class WorkspaceQuestionGenerationController {
    private final WorkspaceQuestionGenerationService service;

    public WorkspaceQuestionGenerationController(WorkspaceQuestionGenerationService service) { this.service = service; }

    public record GenerateRequest(Integer count) {}

    @PostMapping
    public Map<String, Object> generate(Authentication authentication, @PathVariable String workspaceId,
                                        @RequestBody(required = false) GenerateRequest request) {
        int count = request == null || request.count() == null ? 10 : request.count();
        return service.generate(workspaceId, (Long) authentication.getPrincipal(), count);
    }
}
