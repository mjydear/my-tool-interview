package com.myinterview.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.util.LinkedHashMap;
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
        return read(jdbc(workspaceId), workspaceId);
    }

    private Map<String, Object> read(JdbcTemplate jdbc, String workspaceId) {
        try {
            Map<String, Object> result = new LinkedHashMap<>(jdbc.queryForMap("""
                select id, workspace_id, company_name, position_name, jd_text, extracted_profile, status, created_at, updated_at
                  from job_profiles where workspace_id = ?
                """, workspaceId));
            result.put("workspaceId", result.get("workspace_id"));
            result.put("companyName", result.get("company_name"));
            result.put("positionName", result.get("position_name"));
            result.put("jdText", result.get("jd_text"));
            result.put("extractedProfile", result.get("extracted_profile"));
            result.put("createdAt", result.get("created_at"));
            result.put("updatedAt", result.get("updated_at"));
            return result;
        } catch (org.springframework.dao.EmptyResultDataAccessException ignored) {
            return Map.of("workspaceId", workspaceId, "status", "DRAFT", "jdText", "");
        }
    }

    public Map<String, Object> save(String workspaceId, Long userId, String companyName, String positionName, String jdText) {
        access.requireWrite(workspaceId, userId);
        String normalizedJd = jdText == null ? "" : jdText.trim();
        if (normalizedJd.isBlank()) throw new IllegalArgumentException("JD content is required");
        if (companyName != null && companyName.trim().length() > 200) throw new IllegalArgumentException("company name is too long");
        if (positionName != null && positionName.trim().length() > 200) throw new IllegalArgumentException("position name is too long");
        DataSource dataSource = dataSources.require(workspaceId);
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        return new TransactionTemplate(new DataSourceTransactionManager(dataSource)).execute(status -> {
            jdbc.update("""
                insert into job_profiles (workspace_id, company_name, position_name, jd_text, status)
                values (?, ?, ?, ?, 'READY')
                on duplicate key update company_name = values(company_name), position_name = values(position_name),
                    jd_text = values(jd_text), status = 'READY'
                """, workspaceId, blankToNull(companyName), blankToNull(positionName), normalizedJd);
            documents.replaceJobDescription(jdbc, workspaceId, userId, normalizedJd);
            return read(jdbc, workspaceId);
        });
    }

    private JdbcTemplate jdbc(String workspaceId) { return new JdbcTemplate(dataSources.require(workspaceId)); }

    private String blankToNull(String value) {
        String normalized = value == null ? "" : value.trim();
        return normalized.isBlank() ? null : normalized;
    }
}
