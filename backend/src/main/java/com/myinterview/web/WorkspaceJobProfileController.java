package com.myinterview.web;

import com.myinterview.service.WorkspaceJobProfileService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/workspaces/{workspaceId}/job-profile")
public class WorkspaceJobProfileController {
    private final WorkspaceJobProfileService service;

    public WorkspaceJobProfileController(WorkspaceJobProfileService service) { this.service = service; }

    public record SaveRequest(String companyName, String positionName, @NotBlank String jdText) {}

    @GetMapping
    public Map<String, Object> get(Authentication authentication, @PathVariable String workspaceId) {
        return service.get(workspaceId, userId(authentication));
    }

    @PutMapping
    public Map<String, Object> save(Authentication authentication, @PathVariable String workspaceId,
                                    @Valid @RequestBody SaveRequest request) {
        return service.save(workspaceId, userId(authentication), request.companyName(), request.positionName(), request.jdText());
    }

    private Long userId(Authentication authentication) { return (Long) authentication.getPrincipal(); }
}
