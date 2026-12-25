package com.myinterview.service;

import com.myinterview.repository.InvitationMapper;
import com.myinterview.repository.TenantMapper;
import com.myinterview.repository.UserMapper;
import com.myinterview.repository.WorkspaceMapper;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class MembershipService {
    private final TenantService tenants;
    private final TenantMapper tenantMapper;
    private final WorkspaceMapper workspaceMapper;
    private final WorkspaceAccessService workspaceAccess;
    private final InvitationMapper invitations;
    private final UserMapper users;

    public MembershipService(TenantService tenants, TenantMapper tenantMapper, WorkspaceMapper workspaceMapper,
                             WorkspaceAccessService workspaceAccess, InvitationMapper invitations, UserMapper users) {
        this.tenants = tenants;
        this.tenantMapper = tenantMapper;
        this.workspaceMapper = workspaceMapper;
        this.workspaceAccess = workspaceAccess;
        this.invitations = invitations;
        this.users = users;
    }

    public List<TenantMapper.MemberRow> tenantMembers(Long tenantId, Long userId) {
        tenants.requireMember(tenantId, userId);
        return tenantMapper.listMembers(tenantId);
    }

    public List<WorkspaceMapper.MemberRow> workspaceMembers(String workspaceId, Long userId) {
        workspaceAccess.requireMember(workspaceId, userId);
        return workspaceMapper.listMembers(workspaceId);
    }

    @Transactional
    public Map<String, Object> inviteTenant(Long tenantId, Long userId, String email, String roleCode) {
        TenantMapper.MemberRow member = tenantMapper.findMember(tenantId, userId);
        if (member == null || !("TENANT_OWNER".equals(member.getRoleCode()) || "TENANT_ADMIN".equals(member.getRoleCode()))) {
            throw new AccessDeniedException("tenant invitation permission required");
        }
        String role = normalizeRole(roleCode, List.of("TENANT_ADMIN", "MEMBER"));
        return createInvitation(tenantId, null, userId, email, role);
    }

    @Transactional
    public Map<String, Object> inviteWorkspace(String workspaceId, Long userId, String email, String roleCode) {
        workspaceAccess.requireManage(workspaceId, userId);
        WorkspaceMapper.WorkspaceRow workspace = workspaceMapper.findById(workspaceId);
        if (workspace == null) throw new IllegalArgumentException("workspace not found");
        String role = normalizeRole(roleCode, List.of("EDITOR", "INTERVIEWER", "VIEWER"));
        return createInvitation(workspace.getTenantId(), workspaceId, userId, email, role);
    }

    @Transactional
    public Map<String, Object> accept(Long userId, String rawToken) {
        InvitationMapper.Row invitation = invitations.findActive(hash(rawToken));
        if (invitation == null) throw new IllegalArgumentException("invitation is invalid or expired");
        UserMapper.UserRow user = users.findById(userId);
        if (user == null || user.getEmail() == null || !user.getEmail().equalsIgnoreCase(invitation.getInviteEmail())) {
            throw new AccessDeniedException("invitation email does not match current account");
        }
        if (invitation.getWorkspaceId() == null) {
            TenantMapper.MemberRow member = new TenantMapper.MemberRow();
            member.setTenantId(invitation.getTenantId()); member.setUserId(userId); member.setRoleCode(invitation.getRoleCode()); member.setStatus("ACTIVE"); member.setJoinedAt(Instant.now());
            tenantMapper.upsertMember(member);
        } else {
            WorkspaceMapper.MemberRow member = new WorkspaceMapper.MemberRow();
            member.setWorkspaceId(invitation.getWorkspaceId()); member.setUserId(userId); member.setRoleCode(invitation.getRoleCode()); member.setStatus("ACTIVE"); member.setJoinedAt(Instant.now());
            workspaceMapper.upsertMember(member);
        }
        invitations.markAccepted(invitation.getId());
        return Map.of("success", true, "tenantId", invitation.getTenantId(), "workspaceId", invitation.getWorkspaceId() == null ? "" : invitation.getWorkspaceId(), "role", invitation.getRoleCode());
    }

    private Map<String, Object> createInvitation(Long tenantId, String workspaceId, Long inviter, String email, String role) {
        String normalizedEmail = email == null ? "" : email.trim().toLowerCase();
        if (!normalizedEmail.contains("@")) throw new IllegalArgumentException("invite email is invalid");
        String rawToken = UUID.randomUUID() + UUID.randomUUID().toString().replace("-", "");
        InvitationMapper.Row row = new InvitationMapper.Row();
        row.setId(UUID.randomUUID().toString()); row.setTenantId(tenantId); row.setWorkspaceId(workspaceId); row.setInviteEmail(normalizedEmail);
        row.setRoleCode(role); row.setTokenHash(hash(rawToken)); row.setInvitedBy(inviter); row.setExpiresAt(Instant.now().plus(Duration.ofDays(3)));
        invitations.insert(row);
        return Map.of("invitationId", row.getId(), "email", normalizedEmail, "role", role, "token", rawToken, "expiresAt", row.getExpiresAt());
    }

    private String normalizeRole(String roleCode, List<String> allowed) {
        String value = roleCode == null ? "" : roleCode.trim().toUpperCase();
        if (!allowed.contains(value)) throw new IllegalArgumentException("unsupported membership role");
        return value;
    }

    private String hash(String value) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException("invitation token is required");
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (Exception ex) { throw new IllegalStateException("unable to hash invitation token", ex); }
    }
}
