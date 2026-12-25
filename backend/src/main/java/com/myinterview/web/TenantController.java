package com.myinterview.web;

import com.myinterview.domain.Models;
import com.myinterview.service.TenantService;
import com.myinterview.service.MembershipService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/tenants")
public class TenantController {
    private final TenantService tenants;
    private final MembershipService memberships;

    public TenantController(TenantService tenants, MembershipService memberships) { this.tenants = tenants; this.memberships = memberships; }

    public record CreateTenantRequest(@NotBlank String name) {}
    public record InviteRequest(@NotBlank String email, @NotBlank String roleCode) {}

    @GetMapping
    public List<Models.Tenant> list(Authentication authentication) {
        return tenants.listForUser(userId(authentication));
    }

    @PostMapping
    public Models.Tenant create(Authentication authentication, @Valid @RequestBody CreateTenantRequest request) {
        return tenants.createEnterprise(userId(authentication), request.name());
    }

    @GetMapping("/{tenantId}")
    public Models.Tenant get(Authentication authentication, @PathVariable Long tenantId) {
        return tenants.requireMember(tenantId, userId(authentication));
    }

    @GetMapping("/{tenantId}/members")
    public java.util.List<com.myinterview.repository.TenantMapper.MemberRow> members(Authentication authentication, @PathVariable Long tenantId) {
        return memberships.tenantMembers(tenantId, userId(authentication));
    }

    @PostMapping("/{tenantId}/invitations")
    public java.util.Map<String, Object> invite(Authentication authentication, @PathVariable Long tenantId,
                                                @Valid @RequestBody InviteRequest request) {
        return memberships.inviteTenant(tenantId, userId(authentication), request.email(), request.roleCode());
    }

    @PostMapping("/invitations/{token}/accept")
    public java.util.Map<String, Object> accept(Authentication authentication, @PathVariable String token) {
        return memberships.accept(userId(authentication), token);
    }

    private Long userId(Authentication authentication) { return (Long) authentication.getPrincipal(); }
}
