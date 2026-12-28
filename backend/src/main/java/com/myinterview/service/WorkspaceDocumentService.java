package com.myinterview.service;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import javax.sql.DataSource;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
public class WorkspaceDocumentService {
    private static final long MAX_PDF_BYTES = 5L * 1024 * 1024;
    private static final Set<String> DOCUMENT_TYPES = Set.of("JD", "RESUME", "INTERVIEW_EXPERIENCE");
    private static final String METADATA_COLUMNS = """
        id, workspace_id, document_type, file_name, source_url, source_platform, content_type,
        parse_status, parse_error, owner_user_id, created_at, updated_at,
        char_length(coalesce(extracted_text, '')) as content_length
        """;

    private final WorkspaceDataSourceManager dataSources;
    private final WorkspaceAccessService access;

    public WorkspaceDocumentService(WorkspaceDataSourceManager dataSources, WorkspaceAccessService access) {
        this.dataSources = dataSources;
        this.access = access;
    }

    public Map<String, Object> create(String workspaceId, Long userId, String documentType, String fileName,
                                      String sourceUrl, String sourcePlatform, String content) {
        access.requireWrite(workspaceId, userId);
        DocumentInput input = validate(documentType, fileName, sourceUrl, sourcePlatform, content);
        return create(workspaceId, userId, input, "text/plain");
    }

    public Map<String, Object> upload(String workspaceId, Long userId, MultipartFile file, String documentType) {
        access.requireWrite(workspaceId, userId);
        String type = normalizeType(documentType == null ? "RESUME" : documentType);
        if (!"RESUME".equals(type)) throw new IllegalArgumentException("PDF upload supports RESUME documents only");
        if (file == null || file.isEmpty()) throw new IllegalArgumentException("resume PDF is required");
        if (file.getSize() > MAX_PDF_BYTES) throw new IllegalArgumentException("resume PDF must be 5 MB or smaller");
        String fileName = file.getOriginalFilename() == null ? "resume.pdf" : file.getOriginalFilename();
        if (!fileName.toLowerCase(Locale.ROOT).endsWith(".pdf")
                && !"application/pdf".equalsIgnoreCase(file.getContentType())) {
            throw new IllegalArgumentException("only PDF resumes are supported");
        }
        String text;
        try (PDDocument document = PDDocument.load(file.getInputStream())) {
            text = new PDFTextStripper().getText(document).trim();
        } catch (IOException ex) {
            throw new IllegalArgumentException("unable to parse resume PDF", ex);
        }
        if (text.isBlank()) {
            throw new IllegalArgumentException("PDF contains no extractable text. Upload a text PDF instead of a scanned or empty PDF");
        }
        DocumentInput input = validate(type, fileName, null, "UPLOAD", text);
        return create(workspaceId, userId, input, "application/pdf");
    }

    public List<Map<String, Object>> list(String workspaceId, Long userId) {
        access.requireMember(workspaceId, userId);
        return jdbc(workspaceId).query("select " + METADATA_COLUMNS + " from documents where workspace_id = ? order by created_at desc, id desc",
                (rs, row) -> metadata(rs), workspaceId);
    }

    public Map<String, Object> get(String workspaceId, Long userId, Long documentId) {
        access.requireMember(workspaceId, userId);
        return read(jdbc(workspaceId), workspaceId, documentId);
    }

    public Map<String, Object> update(String workspaceId, Long userId, Long documentId, String documentType,
                                      String fileName, String sourceUrl, String sourcePlatform, String content) {
        access.requireWrite(workspaceId, userId);
        DocumentInput input = validate(documentType, fileName, sourceUrl, sourcePlatform, content);
        DataSource dataSource = dataSources.require(workspaceId);
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        return transaction(dataSource).execute(status -> {
            int updated = jdbc.update("""
                update documents set document_type = ?, file_name = ?, source_url = ?, source_platform = ?,
                    content_type = 'text/plain', raw_text = ?, extracted_text = ?, parse_status = 'COMPLETED', parse_error = null
                 where id = ? and workspace_id = ?
                """, input.documentType(), input.fileName(), input.sourceUrl(), input.sourcePlatform(),
                    input.content(), input.content(), documentId, workspaceId);
            if (updated == 0) throw new IllegalArgumentException("document not found");
            jdbc.update("delete from document_chunks where document_id = ?", documentId);
            splitIntoChunks(jdbc, documentId, input.content());
            return read(jdbc, workspaceId, documentId);
        });
    }

    public void delete(String workspaceId, Long userId, Long documentId) {
        access.requireWrite(workspaceId, userId);
        DataSource dataSource = dataSources.require(workspaceId);
        transaction(dataSource).executeWithoutResult(status -> {
            int deleted = new JdbcTemplate(dataSource).update("delete from documents where id = ? and workspace_id = ?", documentId, workspaceId);
            if (deleted == 0) throw new IllegalArgumentException("document not found");
        });
    }

    public void deleteByType(String workspaceId, Long userId, String documentType) {
        access.requireWrite(workspaceId, userId);
        String type = normalizeType(documentType);
        DataSource dataSource = dataSources.require(workspaceId);
        transaction(dataSource).executeWithoutResult(status -> new JdbcTemplate(dataSource).update(
                "delete from documents where workspace_id = ? and document_type = ?", workspaceId, type));
    }

    // The caller's workspace transaction also covers the job profile upsert.
    void replaceJobDescription(JdbcTemplate jdbc, String workspaceId, Long userId, String content) {
        jdbc.update("delete from documents where workspace_id = ? and document_type = 'JD'", workspaceId);
        insert(jdbc, workspaceId, userId, validate("JD", "岗位 JD", null, "MANUAL", content), "text/plain");
    }

    private Map<String, Object> create(String workspaceId, Long userId, DocumentInput input, String contentType) {
        DataSource dataSource = dataSources.require(workspaceId);
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        return transaction(dataSource).execute(status -> {
            Long id = insert(jdbc, workspaceId, userId, input, contentType);
            return read(jdbc, workspaceId, id);
        });
    }

    private Long insert(JdbcTemplate jdbc, String workspaceId, Long userId, DocumentInput input, String contentType) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var statement = connection.prepareStatement("""
                insert into documents (workspace_id, document_type, file_name, source_url, source_platform,
                    content_type, raw_text, extracted_text, parse_status, owner_user_id)
                values (?, ?, ?, ?, ?, ?, ?, ?, 'COMPLETED', ?)
                """, Statement.RETURN_GENERATED_KEYS);
            statement.setString(1, workspaceId);
            statement.setString(2, input.documentType());
            statement.setString(3, input.fileName());
            statement.setString(4, input.sourceUrl());
            statement.setString(5, input.sourcePlatform());
            statement.setString(6, contentType);
            statement.setString(7, input.content());
            statement.setString(8, input.content());
            statement.setLong(9, userId);
            return statement;
        }, keyHolder);
        Number key = keyHolder.getKey();
        if (key == null) throw new IllegalStateException("document id was not generated");
        Long id = key.longValue();
        splitIntoChunks(jdbc, id, input.content());
        return id;
    }

    private Map<String, Object> read(JdbcTemplate jdbc, String workspaceId, Long documentId) {
        try {
            return jdbc.queryForObject("select " + METADATA_COLUMNS + ", raw_text, extracted_text from documents where id = ? and workspace_id = ?",
                    (rs, row) -> {
                        Map<String, Object> result = metadata(rs);
                        result.put("content", rs.getString("extracted_text"));
                        result.put("rawText", rs.getString("raw_text"));
                        result.put("extractedText", rs.getString("extracted_text"));
                        return result;
                    }, documentId, workspaceId);
        } catch (EmptyResultDataAccessException ex) {
            throw new IllegalArgumentException("document not found");
        }
    }

    private Map<String, Object> metadata(ResultSet rs) throws SQLException {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", rs.getLong("id"));
        result.put("workspaceId", rs.getString("workspace_id"));
        result.put("documentType", rs.getString("document_type"));
        result.put("fileName", rs.getString("file_name"));
        result.put("sourceUrl", rs.getString("source_url"));
        result.put("sourcePlatform", rs.getString("source_platform"));
        result.put("contentType", rs.getString("content_type"));
        result.put("parseStatus", rs.getString("parse_status"));
        result.put("parseError", rs.getString("parse_error"));
        result.put("ownerUserId", rs.getLong("owner_user_id"));
        result.put("contentLength", rs.getInt("content_length"));
        result.put("createdAt", rs.getTimestamp("created_at"));
        result.put("updatedAt", rs.getTimestamp("updated_at"));
        // Keep the original metadata names available to existing API callers.
        result.put("workspace_id", result.get("workspaceId"));
        result.put("document_type", result.get("documentType"));
        result.put("file_name", result.get("fileName"));
        result.put("source_url", result.get("sourceUrl"));
        result.put("source_platform", result.get("sourcePlatform"));
        result.put("parse_status", result.get("parseStatus"));
        result.put("created_at", result.get("createdAt"));
        result.put("updated_at", result.get("updatedAt"));
        return result;
    }

    private DocumentInput validate(String documentType, String fileName, String sourceUrl, String sourcePlatform, String content) {
        String normalized = content == null ? "" : content.trim();
        if (normalized.isBlank()) throw new IllegalArgumentException("document content is required");
        String url = optionalText(sourceUrl, 1000, "source URL");
        if (url != null) {
            try {
                URI parsed = URI.create(url);
                if (!("http".equalsIgnoreCase(parsed.getScheme()) || "https".equalsIgnoreCase(parsed.getScheme()))
                        || parsed.getHost() == null || parsed.getHost().isBlank()) {
                    throw new IllegalArgumentException("source URL must be an absolute HTTP or HTTPS URL");
                }
            } catch (IllegalArgumentException ex) {
                throw new IllegalArgumentException("source URL must be an absolute HTTP or HTTPS URL");
            }
        }
        return new DocumentInput(normalizeType(documentType), optionalText(fileName, 255, "file name"), url,
                optionalText(sourcePlatform, 40, "source platform"), normalized);
    }

    private String normalizeType(String value) {
        String type = value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
        if (!DOCUMENT_TYPES.contains(type)) throw new IllegalArgumentException("document type must be JD, RESUME or INTERVIEW_EXPERIENCE");
        return type;
    }

    private String optionalText(String value, int maximum, String label) {
        String normalized = value == null ? "" : value.trim();
        if (normalized.length() > maximum) throw new IllegalArgumentException(label + " is too long");
        return normalized.isBlank() ? null : normalized;
    }

    private JdbcTemplate jdbc(String workspaceId) {
        return new JdbcTemplate(dataSources.require(workspaceId));
    }

    private TransactionTemplate transaction(DataSource dataSource) {
        return new TransactionTemplate(new DataSourceTransactionManager(dataSource));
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
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException("unable to hash document chunk", ex);
        }
    }

    private record DocumentInput(String documentType, String fileName, String sourceUrl, String sourcePlatform, String content) {}
}
