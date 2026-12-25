package com.myinterview.web;

import com.myinterview.domain.Models;
import com.myinterview.service.WorkspaceService;
import com.myinterview.service.MembershipService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
public class WorkspaceController {
    private final WorkspaceService workspaces;
    private final MembershipService memberships;

    public WorkspaceController(WorkspaceService workspaces, MembershipService memberships) { this.workspaces = workspaces; this.memberships = memberships; }

    public record CreateWorkspaceRequest(@NotBlank String name, String companyName, String positionName) {}
    public record InviteRequest(@NotBlank String email, @NotBlank String roleCode) {}

    @GetMapping("/api/tenants/{tenantId}/workspaces")
    public List<Models.Workspace> list(Authentication authentication, @PathVariable Long tenantId) {
        return workspaces.list(userId(authentication), tenantId);
    }

    @PostMapping("/api/tenants/{tenantId}/workspaces")
    public Models.Workspace create(Authentication authentication, @PathVariable Long tenantId,
                                   @Valid @RequestBody CreateWorkspaceRequest request) {
        return workspaces.create(userId(authentication), tenantId, request.name(), request.companyName(), request.positionName());
    }

    @GetMapping("/api/workspaces/{workspaceId}")
    public Models.Workspace get(Authentication authentication, @PathVariable String workspaceId) {
        return workspaces.get(workspaceId, userId(authentication));
    }

    @GetMapping("/api/workspaces/{workspaceId}/members")
    public java.util.List<com.myinterview.repository.WorkspaceMapper.MemberRow> members(Authentication authentication, @PathVariable String workspaceId) {
        return memberships.workspaceMembers(workspaceId, userId(authentication));
    }

    @PostMapping("/api/workspaces/{workspaceId}/invitations")
    public java.util.Map<String, Object> invite(Authentication authentication, @PathVariable String workspaceId,
                                                @Valid @RequestBody InviteRequest request) {
        return memberships.inviteWorkspace(workspaceId, userId(authentication), request.email(), request.roleCode());
    }

    private Long userId(Authentication authentication) { return (Long) authentication.getPrincipal(); }
}
