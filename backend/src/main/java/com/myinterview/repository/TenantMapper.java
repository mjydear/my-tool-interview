package com.myinterview.repository;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.Instant;
import java.util.List;

@Mapper
public interface TenantMapper {
    @Insert("""
        insert into tenants (tenant_type, name, owner_user_id, status, plan_code, created_at)
        values (#{tenantType}, #{name}, #{ownerUserId}, #{status}, #{planCode}, #{createdAt})
        """)
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insertTenant(TenantRow row);

    @Insert("""
        insert into tenant_members (tenant_id, user_id, role_code, status, joined_at)
        values (#{tenantId}, #{userId}, #{roleCode}, #{status}, #{joinedAt})
        on duplicate key update role_code = values(role_code), status = values(status)
        """)
    int upsertMember(MemberRow row);

    @Select("""
        select id, tenant_type, name, owner_user_id, status, plan_code, created_at, updated_at
          from tenants where id = #{id}
        """)
    TenantRow findById(@Param("id") Long id);

    @Select("""
        select t.id, t.tenant_type, t.name, t.owner_user_id, t.status, t.plan_code, t.created_at, t.updated_at
          from tenants t join tenant_members m on m.tenant_id = t.id
         where m.user_id = #{userId} and m.status = 'ACTIVE' and t.status = 'ACTIVE'
         order by t.created_at
        """)
    List<TenantRow> listByUser(@Param("userId") Long userId);

    @Select("""
        select id, tenant_type, name, owner_user_id, status, plan_code, created_at, updated_at
          from tenants where owner_user_id = #{userId} and tenant_type = 'PERSONAL'
         order by id limit 1
        """)
    TenantRow findPersonalByOwner(@Param("userId") Long userId);

    @Select("""
        select tenant_id, user_id, role_code, status, joined_at
          from tenant_members where tenant_id = #{tenantId} and user_id = #{userId}
        """)
    MemberRow findMember(@Param("tenantId") Long tenantId, @Param("userId") Long userId);

    @Select("""
        select tenant_id, user_id, role_code, status, joined_at
          from tenant_members where tenant_id = #{tenantId} order by joined_at
        """)
    List<MemberRow> listMembers(@Param("tenantId") Long tenantId);

    @org.apache.ibatis.annotations.Update("update tenant_members set role_code = #{roleCode} where tenant_id = #{tenantId} and user_id = #{userId}")
    int updateMemberRole(@Param("tenantId") Long tenantId, @Param("userId") Long userId, @Param("roleCode") String roleCode);

    @org.apache.ibatis.annotations.Delete("delete from tenant_members where tenant_id = #{tenantId} and user_id = #{userId}")
    int removeMember(@Param("tenantId") Long tenantId, @Param("userId") Long userId);

    class TenantRow {
        private Long id;
        private String tenantType;
        private String name;
        private Long ownerUserId;
        private String status;
        private String planCode;
        private Instant createdAt;
        private Instant updatedAt;
        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }
        public String getTenantType() { return tenantType; }
        public void setTenantType(String tenantType) { this.tenantType = tenantType; }
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public Long getOwnerUserId() { return ownerUserId; }
        public void setOwnerUserId(Long ownerUserId) { this.ownerUserId = ownerUserId; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        public String getPlanCode() { return planCode; }
        public void setPlanCode(String planCode) { this.planCode = planCode; }
        public Instant getCreatedAt() { return createdAt; }
        public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
        public Instant getUpdatedAt() { return updatedAt; }
        public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
    }

    class MemberRow {
        private Long tenantId;
        private Long userId;
        private String roleCode;
        private String status;
        private Instant joinedAt;
        public Long getTenantId() { return tenantId; }
        public void setTenantId(Long tenantId) { this.tenantId = tenantId; }
        public Long getUserId() { return userId; }
        public void setUserId(Long userId) { this.userId = userId; }
        public String getRoleCode() { return roleCode; }
        public void setRoleCode(String roleCode) { this.roleCode = roleCode; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        public Instant getJoinedAt() { return joinedAt; }
        public void setJoinedAt(Instant joinedAt) { this.joinedAt = joinedAt; }
    }
}
