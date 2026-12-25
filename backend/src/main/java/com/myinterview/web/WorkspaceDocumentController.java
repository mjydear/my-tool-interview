package com.myinterview.web;

import com.myinterview.service.WorkspaceDocumentService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/workspaces/{workspaceId}/documents")
public class WorkspaceDocumentController {
    private final WorkspaceDocumentService service;

    public WorkspaceDocumentController(WorkspaceDocumentService service) { this.service = service; }

    public record CreateRequest(@NotBlank String documentType, String fileName, String sourceUrl,
                                String sourcePlatform, @NotBlank String content) {}

    @PostMapping
    public Map<String, Object> create(Authentication authentication, @PathVariable String workspaceId,
                                      @Valid @RequestBody CreateRequest request) {
        return service.create(workspaceId, userId(authentication), request.documentType(), request.fileName(),
                request.sourceUrl(), request.sourcePlatform(), request.content());
    }

    @GetMapping
    public List<Map<String, Object>> list(Authentication authentication, @PathVariable String workspaceId) {
        return service.list(workspaceId, userId(authentication));
    }

    @DeleteMapping("/{documentId}")
    public Map<String, Object> delete(Authentication authentication, @PathVariable String workspaceId,
                                      @PathVariable Long documentId) {
        service.delete(workspaceId, userId(authentication), documentId);
        return Map.of("success", true);
    }

    private Long userId(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof Long id)) {
            throw new org.springframework.security.authentication.AuthenticationCredentialsNotFoundException("login required");
        }
        return id;
    }
}
