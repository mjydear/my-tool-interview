package com.myinterview.service;

import com.myinterview.domain.Models;
import com.myinterview.repository.WorkspaceMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class WorkspaceService {
    private final WorkspaceMapper mapper;
    private final TenantService tenants;
    private final WorkspaceDatabaseProvisioner provisioner;
    private final WorkspaceAccessService access;

    public WorkspaceService(WorkspaceMapper mapper, TenantService tenants, WorkspaceDatabaseProvisioner provisioner,
                            WorkspaceAccessService access) {
        this.mapper = mapper;
        this.tenants = tenants;
        this.provisioner = provisioner;
        this.access = access;
    }

    @Transactional
    public Models.Workspace create(Long userId, Long tenantId, String name, String companyName, String positionName) {
        tenants.requireMember(tenantId, userId);
        String id = UUID.randomUUID().toString();
        WorkspaceMapper.WorkspaceRow row = new WorkspaceMapper.WorkspaceRow();
        row.setId(id);
        row.setTenantId(tenantId);
        row.setOwnerUserId(userId);
        row.setName(requireName(name));
        row.setCompanyName(blankToNull(companyName));
        row.setPositionName(blankToNull(positionName));
        row.setStatus("PROVISIONING");
        row.setIsolationMode("DATABASE");
        row.setCreatedAt(Instant.now());
        mapper.insertWorkspace(row);

        WorkspaceMapper.MemberRow member = new WorkspaceMapper.MemberRow();
        member.setWorkspaceId(id);
        member.setUserId(userId);
        member.setRoleCode("WORKSPACE_OWNER");
        member.setStatus("ACTIVE");
        member.setJoinedAt(Instant.now());
        mapper.upsertMember(member);

        try {
            WorkspaceDatabaseProvisioner.ProvisionedDatabase database = provisioner.provision(id);
            WorkspaceMapper.DatabaseRow databaseRow = new WorkspaceMapper.DatabaseRow();
            databaseRow.setWorkspaceId(id);
            databaseRow.setDatabaseName(database.databaseName());
            databaseRow.setDatabaseHost(database.host());
            databaseRow.setDatabasePort(database.port());
            databaseRow.setDatabaseUsername(database.username());
            databaseRow.setDatabasePasswordCiphertext(database.passwordCiphertext());
            databaseRow.setSchemaVersion(database.schemaVersion());
            databaseRow.setStatus(database.status());
            mapper.insertDatabase(databaseRow);
            mapper.updateStatus(id, "DISABLED".equals(database.status()) ? "PROVISIONING" : "READY");
        } catch (RuntimeException ex) {
            WorkspaceMapper.DatabaseRow failed = new WorkspaceMapper.DatabaseRow();
            failed.setWorkspaceId(id);
            failed.setDatabaseName("");
            failed.setDatabaseHost("");
            failed.setDatabasePort(0);
            failed.setDatabaseUsername("");
            failed.setDatabasePasswordCiphertext("");
            failed.setStatus("FAILED");
            failed.setLastError(ex.getMessage());
            mapper.insertDatabase(failed);
            mapper.updateStatus(id, "FAILED");
        }
        return toModel(mapper.findById(id));
    }

    public List<Models.Workspace> list(Long userId, Long tenantId) {
        tenants.requireMember(tenantId, userId);
        return mapper.listAccessible(tenantId, userId).stream().map(this::toModel).toList();
    }

    public Models.Workspace get(String workspaceId, Long userId) {
        access.requireMember(workspaceId, userId);
        WorkspaceMapper.WorkspaceRow row = mapper.findById(workspaceId);
        if (row == null) throw new IllegalArgumentException("workspace not found");
        return toModel(row);
    }

    private Models.Workspace toModel(WorkspaceMapper.WorkspaceRow row) {
        if (row == null) throw new IllegalStateException("workspace was not persisted");
        return new Models.Workspace(row.getId(), row.getTenantId(), row.getOwnerUserId(), row.getName(),
                row.getCompanyName(), row.getPositionName(), row.getStatus(), row.getIsolationMode(),
                row.getCreatedAt(), row.getUpdatedAt());
    }

    private String requireName(String value) {
        String normalized = value == null ? "" : value.trim();
        if (normalized.isBlank() || normalized.length() > 200) throw new IllegalArgumentException("workspace name is required");
        return normalized;
    }

    private String blankToNull(String value) {
        String normalized = value == null ? "" : value.trim();
        return normalized.isBlank() ? null : normalized;
    }
}
