package com.myinterview.repository;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.Instant;

@Mapper
public interface InvitationMapper {
    @Insert("""
        insert into invitations (id, tenant_id, workspace_id, invite_email, role_code, token_hash, invited_by, expires_at)
        values (#{id}, #{tenantId}, #{workspaceId}, #{inviteEmail}, #{roleCode}, #{tokenHash}, #{invitedBy}, #{expiresAt})
        """)
    int insert(Row row);

    @Select("""
        select id, tenant_id, workspace_id, invite_email, role_code, token_hash, invited_by, expires_at, accepted_at, created_at
          from invitations where token_hash = #{tokenHash} and accepted_at is null and expires_at > CURRENT_TIMESTAMP(3)
        """)
    Row findActive(@Param("tokenHash") String tokenHash);

    @Update("update invitations set accepted_at = CURRENT_TIMESTAMP(3) where id = #{id} and accepted_at is null")
    int markAccepted(@Param("id") String id);

    class Row {
        private String id;
        private Long tenantId;
        private String workspaceId;
        private String inviteEmail;
        private String roleCode;
        private String tokenHash;
        private Long invitedBy;
        private Instant expiresAt;
        private Instant acceptedAt;
        private Instant createdAt;
        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public Long getTenantId() { return tenantId; }
        public void setTenantId(Long tenantId) { this.tenantId = tenantId; }
        public String getWorkspaceId() { return workspaceId; }
        public void setWorkspaceId(String workspaceId) { this.workspaceId = workspaceId; }
        public String getInviteEmail() { return inviteEmail; }
        public void setInviteEmail(String inviteEmail) { this.inviteEmail = inviteEmail; }
        public String getRoleCode() { return roleCode; }
        public void setRoleCode(String roleCode) { this.roleCode = roleCode; }
        public String getTokenHash() { return tokenHash; }
        public void setTokenHash(String tokenHash) { this.tokenHash = tokenHash; }
        public Long getInvitedBy() { return invitedBy; }
        public void setInvitedBy(Long invitedBy) { this.invitedBy = invitedBy; }
        public Instant getExpiresAt() { return expiresAt; }
        public void setExpiresAt(Instant expiresAt) { this.expiresAt = expiresAt; }
        public Instant getAcceptedAt() { return acceptedAt; }
        public void setAcceptedAt(Instant acceptedAt) { this.acceptedAt = acceptedAt; }
        public Instant getCreatedAt() { return createdAt; }
        public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    }
}
