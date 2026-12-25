package com.myinterview.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

@Service
public class WorkspaceDocumentService {
    private final WorkspaceDataSourceManager dataSources;
    private final WorkspaceAccessService access;

    public WorkspaceDocumentService(WorkspaceDataSourceManager dataSources, WorkspaceAccessService access) {
        this.dataSources = dataSources;
        this.access = access;
    }

    public Map<String, Object> create(String workspaceId, Long userId, String documentType, String fileName,
                                      String sourceUrl, String sourcePlatform, String content) {
        access.requireWrite(workspaceId, userId);
        String normalized = content == null ? "" : content.trim();
        if (normalized.isBlank()) throw new IllegalArgumentException("document content is required");
        JdbcTemplate jdbc = jdbc(workspaceId);
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var statement = connection.prepareStatement("""
                insert into documents (workspace_id, document_type, file_name, source_url, source_platform,
                    content_type, raw_text, extracted_text, parse_status, owner_user_id)
                values (?, ?, ?, ?, ?, ?, ?, ?, 'COMPLETED', ?)
                """, java.sql.Statement.RETURN_GENERATED_KEYS);
            statement.setString(1, workspaceId);
            statement.setString(2, normalize(documentType, "INTERVIEW_EXPERIENCE"));
            statement.setString(3, fileName);
            statement.setString(4, sourceUrl);
            statement.setString(5, sourcePlatform);
            statement.setString(6, "text/plain");
            statement.setString(7, normalized);
            statement.setString(8, normalized);
            statement.setLong(9, userId);
            return statement;
        }, keyHolder);
        Number key = keyHolder.getKey();
        if (key == null) throw new IllegalStateException("document id was not generated");
        Long id = key.longValue();
        splitIntoChunks(jdbc, id, normalized);
        return jdbc.queryForMap("""
            select id, workspace_id, document_type, file_name, source_url, source_platform,
                   parse_status, created_at, updated_at
              from documents where id = ?
            """, id);
    }

    public List<Map<String, Object>> list(String workspaceId, Long userId) {
        access.requireMember(workspaceId, userId);
        return jdbc(workspaceId).queryForList("""
            select id, workspace_id, document_type, file_name, source_url, source_platform,
                   parse_status, created_at, updated_at
              from documents order by created_at desc
            """);
    }

    public void delete(String workspaceId, Long userId, Long documentId) {
        access.requireWrite(workspaceId, userId);
        jdbc(workspaceId).update("delete from documents where id = ?", documentId);
    }

    public void deleteByType(String workspaceId, Long userId, String documentType) {
        access.requireWrite(workspaceId, userId);
        jdbc(workspaceId).update("delete from documents where document_type = ?", normalize(documentType, "INTERVIEW_EXPERIENCE"));
    }

    private JdbcTemplate jdbc(String workspaceId) {
        DataSource dataSource = dataSources.require(workspaceId);
        return new JdbcTemplate(dataSource);
    }

    private void splitIntoChunks(JdbcTemplate jdbc, Long documentId, String content) {
        int chunkSize = 1600;
        int index = 0;
        for (int offset = 0; offset < content.length(); offset += chunkSize) {
            String chunk = content.substring(offset, Math.min(content.length(), offset + chunkSize));
            jdbc.update("insert into document_chunks (document_id, chunk_index, content, content_hash) values (?, ?, ?, ?)",
                    documentId, index++, chunk, sha256(chunk));
        }
    }

    private String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("unable to hash document chunk", ex);
        }
    }

    private String normalize(String value, String fallback) {
        String normalized = value == null ? "" : value.trim().toUpperCase();
        return normalized.isBlank() ? fallback : normalized;
    }
}
