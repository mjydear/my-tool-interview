package com.myinterview.web;

import com.myinterview.domain.WorkspaceInterviewModels.AnswerRequest;
import com.myinterview.domain.WorkspaceInterviewModels.Interview;
import com.myinterview.domain.WorkspaceInterviewModels.StartRequest;
import com.myinterview.service.WorkspaceInterviewService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/workspaces/{workspaceId}/interviews")
public class WorkspaceInterviewController {
    private final WorkspaceInterviewService service;

    public WorkspaceInterviewController(WorkspaceInterviewService service) {
        this.service = service;
    }

    @GetMapping
    public List<Interview> list(Authentication authentication, @PathVariable String workspaceId,
                                @RequestParam(required = false) String status) {
        return service.list(workspaceId, (Long) authentication.getPrincipal(), status);
    }

    @PostMapping
    public Interview start(Authentication authentication, @PathVariable String workspaceId,
                           @RequestBody StartRequest request) {
        return service.start(workspaceId, (Long) authentication.getPrincipal(), request);
    }

    @GetMapping("/{id}")
    public Interview get(Authentication authentication, @PathVariable String workspaceId, @PathVariable Long id) {
        return service.get(workspaceId, (Long) authentication.getPrincipal(), id);
    }

    @PostMapping("/{id}/answers")
    public Interview answer(Authentication authentication, @PathVariable String workspaceId, @PathVariable Long id,
                            @RequestBody AnswerRequest request) {
        return service.answer(workspaceId, (Long) authentication.getPrincipal(), id, request);
    }

    @PostMapping("/{id}/finish")
    public Interview finish(Authentication authentication, @PathVariable String workspaceId, @PathVariable Long id) {
        return service.finish(workspaceId, (Long) authentication.getPrincipal(), id);
    }

    @PostMapping("/{id}/abandon")
    public Interview abandon(Authentication authentication, @PathVariable String workspaceId, @PathVariable Long id) {
        return service.abandon(workspaceId, (Long) authentication.getPrincipal(), id);
    }

    @PostMapping("/{id}/review")
    public Interview review(Authentication authentication, @PathVariable String workspaceId, @PathVariable Long id) {
        return service.review(workspaceId, (Long) authentication.getPrincipal(), id);
    }
}
