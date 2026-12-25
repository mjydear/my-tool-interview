package com.myinterview.repository;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.Instant;
import java.util.List;

@Mapper
public interface WorkspaceMapper {
    @Insert("""
        insert into workspaces (id, tenant_id, owner_user_id, name, company_name, position_name, status, isolation_mode, created_at)
        values (#{id}, #{tenantId}, #{ownerUserId}, #{name}, #{companyName}, #{positionName}, #{status}, #{isolationMode}, #{createdAt})
        """)
    int insertWorkspace(WorkspaceRow row);

    @Insert("""
        insert into workspace_members (workspace_id, user_id, role_code, status, joined_at)
        values (#{workspaceId}, #{userId}, #{roleCode}, #{status}, #{joinedAt})
        on duplicate key update role_code = values(role_code), status = values(status)
        """)
    int upsertMember(MemberRow row);

    @Insert("""
        insert into workspace_databases (workspace_id, database_name, database_host, database_port,
            database_username, database_password_ciphertext, schema_version, status, last_error)
        values (#{workspaceId}, #{databaseName}, #{databaseHost}, #{databasePort}, #{databaseUsername},
            #{databasePasswordCiphertext}, #{schemaVersion}, #{status}, #{lastError})
        """)
    int insertDatabase(DatabaseRow row);

    @Update("update workspaces set status = #{status} where id = #{id}")
    int updateStatus(@Param("id") String id, @Param("status") String status);

    @Update("""
        update workspace_databases set status = #{status}, schema_version = #{schemaVersion}, last_error = #{lastError}
         where workspace_id = #{workspaceId}
        """)
    int updateDatabaseStatus(DatabaseRow row);

    @Select("""
        select id, tenant_id, owner_user_id, name, company_name, position_name, status, isolation_mode, created_at, updated_at
          from workspaces where id = #{id} and deleted_at is null
        """)
    WorkspaceRow findById(@Param("id") String id);

    @Select("""
        select w.id, w.tenant_id, w.owner_user_id, w.name, w.company_name, w.position_name, w.status,
               w.isolation_mode, w.created_at, w.updated_at
          from workspaces w
          join workspace_members m on m.workspace_id = w.id
         where w.tenant_id = #{tenantId} and m.user_id = #{userId}
           and m.status = 'ACTIVE' and w.deleted_at is null
         order by w.updated_at desc
        """)
    List<WorkspaceRow> listAccessible(@Param("tenantId") Long tenantId, @Param("userId") Long userId);

    @Select("""
        select workspace_id, user_id, role_code, status, joined_at
          from workspace_members where workspace_id = #{workspaceId} and user_id = #{userId}
        """)
    MemberRow findMember(@Param("workspaceId") String workspaceId, @Param("userId") Long userId);

    @Select("select workspace_id, user_id, role_code, status, joined_at from workspace_members where workspace_id = #{workspaceId} order by joined_at")
    List<MemberRow> listMembers(@Param("workspaceId") String workspaceId);

    @org.apache.ibatis.annotations.Update("update workspace_members set role_code = #{roleCode} where workspace_id = #{workspaceId} and user_id = #{userId}")
    int updateMemberRole(@Param("workspaceId") String workspaceId, @Param("userId") Long userId, @Param("roleCode") String roleCode);

    @org.apache.ibatis.annotations.Delete("delete from workspace_members where workspace_id = #{workspaceId} and user_id = #{userId}")
    int removeMember(@Param("workspaceId") String workspaceId, @Param("userId") Long userId);

    @Select("""
        select workspace_id, database_name, database_host, database_port, database_username,
               database_password_ciphertext, schema_version, status, last_error
          from workspace_databases where workspace_id = #{workspaceId}
        """)
    DatabaseRow findDatabase(@Param("workspaceId") String workspaceId);

    class WorkspaceRow {
        private String id;
        private Long tenantId;
        private Long ownerUserId;
        private String name;
        private String companyName;
        private String positionName;
        private String status;
        private String isolationMode;
        private Instant createdAt;
        private Instant updatedAt;
        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public Long getTenantId() { return tenantId; }
        public void setTenantId(Long tenantId) { this.tenantId = tenantId; }
        public Long getOwnerUserId() { return ownerUserId; }
        public void setOwnerUserId(Long ownerUserId) { this.ownerUserId = ownerUserId; }
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getCompanyName() { return companyName; }
        public void setCompanyName(String companyName) { this.companyName = companyName; }
        public String getPositionName() { return positionName; }
        public void setPositionName(String positionName) { this.positionName = positionName; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        public String getIsolationMode() { return isolationMode; }
        public void setIsolationMode(String isolationMode) { this.isolationMode = isolationMode; }
        public Instant getCreatedAt() { return createdAt; }
        public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
        public Instant getUpdatedAt() { return updatedAt; }
        public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
    }

    class MemberRow {
        private String workspaceId;
        private Long userId;
        private String roleCode;
        private String status;
        private Instant joinedAt;
        public String getWorkspaceId() { return workspaceId; }
        public void setWorkspaceId(String workspaceId) { this.workspaceId = workspaceId; }
        public Long getUserId() { return userId; }
        public void setUserId(Long userId) { this.userId = userId; }
        public String getRoleCode() { return roleCode; }
        public void setRoleCode(String roleCode) { this.roleCode = roleCode; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        public Instant getJoinedAt() { return joinedAt; }
        public void setJoinedAt(Instant joinedAt) { this.joinedAt = joinedAt; }
    }

    class DatabaseRow {
        private String workspaceId;
        private String databaseName;
        private String databaseHost;
        private int databasePort;
        private String databaseUsername;
        private String databasePasswordCiphertext;
        private String schemaVersion;
        private String status;
        private String lastError;
        public String getWorkspaceId() { return workspaceId; }
        public void setWorkspaceId(String workspaceId) { this.workspaceId = workspaceId; }
        public String getDatabaseName() { return databaseName; }
        public void setDatabaseName(String databaseName) { this.databaseName = databaseName; }
        public String getDatabaseHost() { return databaseHost; }
        public void setDatabaseHost(String databaseHost) { this.databaseHost = databaseHost; }
        public int getDatabasePort() { return databasePort; }
        public void setDatabasePort(int databasePort) { this.databasePort = databasePort; }
        public String getDatabaseUsername() { return databaseUsername; }
        public void setDatabaseUsername(String databaseUsername) { this.databaseUsername = databaseUsername; }
        public String getDatabasePasswordCiphertext() { return databasePasswordCiphertext; }
        public void setDatabasePasswordCiphertext(String databasePasswordCiphertext) { this.databasePasswordCiphertext = databasePasswordCiphertext; }
        public String getSchemaVersion() { return schemaVersion; }
        public void setSchemaVersion(String schemaVersion) { this.schemaVersion = schemaVersion; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        public String getLastError() { return lastError; }
        public void setLastError(String lastError) { this.lastError = lastError; }
    }
}
