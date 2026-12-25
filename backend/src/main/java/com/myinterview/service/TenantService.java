package com.myinterview.service;

import com.myinterview.domain.Models;
import com.myinterview.repository.TenantMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.annotation.Value;

import java.time.Instant;
import java.util.List;

@Service
public class TenantService {
    private final TenantMapper mapper;
    private final boolean demoMode;

    public TenantService(TenantMapper mapper, @Value("${app.demo-mode:true}") boolean demoMode) {
        this.mapper = mapper;
        this.demoMode = demoMode;
    }

    @Transactional
    public Models.Tenant ensurePersonalTenant(Long userId, String login) {
        if (demoMode) return null;
        TenantMapper.TenantRow existing = mapper.findPersonalByOwner(userId);
        if (existing != null) return toModel(existing);
        TenantMapper.TenantRow tenant = new TenantMapper.TenantRow();
        tenant.setTenantType("PERSONAL");
        tenant.setName((login == null || login.isBlank() ? "我的" : login) + "的求职空间");
        tenant.setOwnerUserId(userId);
        tenant.setStatus("ACTIVE");
        tenant.setPlanCode("FREE");
        tenant.setCreatedAt(Instant.now());
        mapper.insertTenant(tenant);

        TenantMapper.MemberRow member = new TenantMapper.MemberRow();
        member.setTenantId(tenant.getId());
        member.setUserId(userId);
        member.setRoleCode("TENANT_OWNER");
        member.setStatus("ACTIVE");
        member.setJoinedAt(Instant.now());
        mapper.upsertMember(member);
        return toModel(tenant);
    }

    public List<Models.Tenant> listForUser(Long userId) {
        if (demoMode) return List.of();
        return mapper.listByUser(userId).stream().map(this::toModel).toList();
    }

    @Transactional
    public Models.Tenant createEnterprise(Long userId, String name) {
        if (demoMode) throw new IllegalStateException("enterprise tenants are unavailable in demo mode");
        String normalized = name == null ? "" : name.trim();
        if (normalized.isBlank() || normalized.length() > 200) throw new IllegalArgumentException("tenant name is required");
        TenantMapper.TenantRow tenant = new TenantMapper.TenantRow();
        tenant.setTenantType("ENTERPRISE");
        tenant.setName(normalized);
        tenant.setOwnerUserId(userId);
        tenant.setStatus("ACTIVE");
        tenant.setPlanCode("FREE");
        tenant.setCreatedAt(Instant.now());
        mapper.insertTenant(tenant);
        TenantMapper.MemberRow member = new TenantMapper.MemberRow();
        member.setTenantId(tenant.getId());
        member.setUserId(userId);
        member.setRoleCode("TENANT_OWNER");
        member.setStatus("ACTIVE");
        member.setJoinedAt(Instant.now());
        mapper.upsertMember(member);
        return toModel(tenant);
    }

    public Models.Tenant requireMember(Long tenantId, Long userId) {
        TenantMapper.MemberRow member = mapper.findMember(tenantId, userId);
        if (member == null || !"ACTIVE".equalsIgnoreCase(member.getStatus())) {
            throw new org.springframework.security.access.AccessDeniedException("tenant access denied");
        }
        TenantMapper.TenantRow tenant = mapper.findById(tenantId);
        if (tenant == null || !"ACTIVE".equalsIgnoreCase(tenant.getStatus())) {
            throw new IllegalArgumentException("tenant not found");
        }
        return toModel(tenant);
    }

    private Models.Tenant toModel(TenantMapper.TenantRow row) {
        return new Models.Tenant(row.getId(), row.getTenantType(), row.getName(), row.getOwnerUserId(),
                row.getStatus(), row.getPlanCode(), row.getCreatedAt(), row.getUpdatedAt());
    }
}
