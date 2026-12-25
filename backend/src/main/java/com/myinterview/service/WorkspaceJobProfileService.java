package com.myinterview.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;

import java.sql.Statement;
import java.util.Map;

@Service
public class WorkspaceJobProfileService {
    private final WorkspaceDataSourceManager dataSources;
    private final WorkspaceAccessService access;
    private final WorkspaceDocumentService documents;

    public WorkspaceJobProfileService(WorkspaceDataSourceManager dataSources, WorkspaceAccessService access,
                                      WorkspaceDocumentService documents) {
        this.dataSources = dataSources;
        this.access = access;
        this.documents = documents;
    }

    public Map<String, Object> get(String workspaceId, Long userId) {
        access.requireMember(workspaceId, userId);
        try {
            return jdbc(workspaceId).queryForMap("""
                select id, workspace_id, company_name, position_name, jd_text, extracted_profile, status, created_at, updated_at
                  from job_profiles where workspace_id = ?
                """, workspaceId);
        } catch (org.springframework.dao.EmptyResultDataAccessException ignored) {
            return Map.of("workspaceId", workspaceId, "status", "DRAFT", "jdText", "");
        }
    }

    public Map<String, Object> save(String workspaceId, Long userId, String companyName, String positionName, String jdText) {
        access.requireWrite(workspaceId, userId);
        String normalizedJd = jdText == null ? "" : jdText.trim();
        if (normalizedJd.isBlank()) throw new IllegalArgumentException("JD content is required");
        JdbcTemplate jdbc = jdbc(workspaceId);
        Integer count = jdbc.queryForObject("select count(*) from job_profiles where workspace_id = ?", Integer.class, workspaceId);
        if (count != null && count > 0) {
            jdbc.update("""
                update job_profiles set company_name = ?, position_name = ?, jd_text = ?, status = 'READY'
                 where workspace_id = ?
                """, blankToNull(companyName), blankToNull(positionName), normalizedJd, workspaceId);
        } else {
            jdbc.update("""
                insert into job_profiles (workspace_id, company_name, position_name, jd_text, status)
                values (?, ?, ?, ?, 'READY')
                """, workspaceId, blankToNull(companyName), blankToNull(positionName), normalizedJd);
        }
        documents.deleteByType(workspaceId, userId, "JD");
        documents.create(workspaceId, userId, "JD", "岗位 JD", null, "MANUAL", normalizedJd);
        return get(workspaceId, userId);
    }

    private JdbcTemplate jdbc(String workspaceId) { return new JdbcTemplate(dataSources.require(workspaceId)); }

    private String blankToNull(String value) {
        String normalized = value == null ? "" : value.trim();
        return normalized.isBlank() ? null : normalized;
    }
}
