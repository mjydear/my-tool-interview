package com.myinterview.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.myinterview.integration.UserLlmClientService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
public class WorkspaceQuestionGenerationService {
    private static final int DEFAULT_COUNT = 10;
    private static final int MAX_COUNT = 30;
    private static final int MAX_CONTEXT_CHARS = 28_000;
    private static final String TRUNCATED_CONTEXT_MARKER = "\n[document truncated]";
    private static final Set<String> QUESTION_TYPES = Set.of("TECHNICAL", "PROJECT", "SCENARIO", "BEHAVIORAL");
    private static final Set<String> DIFFICULTIES = Set.of("BEGINNER", "INTERMEDIATE", "ADVANCED");

    private final WorkspaceDataSourceManager dataSources;
    private final WorkspaceAccessService access;
    private final UserLlmClientService llm;
    private final ObjectMapper objectMapper;

    public WorkspaceQuestionGenerationService(WorkspaceDataSourceManager dataSources, WorkspaceAccessService access,
                                              UserLlmClientService llm, ObjectMapper objectMapper) {
        this.dataSources = dataSources;
        this.access = access;
        this.llm = llm;
        this.objectMapper = objectMapper;
    }

    public Map<String, Object> generate(String workspaceId, Long userId, Integer requestedCount) {
        access.requireWrite(workspaceId, userId);
        int count = requestedCount == null ? DEFAULT_COUNT : requestedCount;
        if (count < 1 || count > MAX_COUNT) throw new IllegalArgumentException("count must be between 1 and 30");
        DataSource dataSource = dataSources.require(workspaceId);
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        List<SourceDocument> documents = jdbc.query("""
            select id, document_type, extracted_text from documents
             where workspace_id = ? and extracted_text is not null and trim(extracted_text) <> ''
             order by created_at desc, id desc limit 20
            """, (rs, row) -> new SourceDocument(rs.getLong("id"), rs.getString("document_type"), rs.getString("extracted_text")), workspaceId);
        if (documents.isEmpty()) throw new IllegalStateException("请先上传 JD、简历或面经资料");
        String prompt = prompt(count, documents);
        String output = llm.complete(userId, prompt);
        List<GeneratedQuestion> questions = parseAndValidate(output, documents, count);
        Long setId = new TransactionTemplate(new DataSourceTransactionManager(dataSource)).execute(status -> {
            Long id = insertQuestionSet(jdbc, workspaceId, userId, "AI 岗位专属题集");
            for (GeneratedQuestion question : questions) insertQuestion(jdbc, id, userId, question);
            return id;
        });
        List<Map<String, Object>> saved = detailQuestions(jdbc, setId);
        return Map.of("questionSetId", setId, "id", setId, "count", saved.size(), "questions", saved);
    }

    public List<Map<String, Object>> list(String workspaceId, Long userId) {
        access.requireMember(workspaceId, userId);
        JdbcTemplate jdbc = new JdbcTemplate(dataSources.require(workspaceId));
        return jdbc.query("""
            select qs.id, qs.name, qs.status, qs.created_at, qs.created_by, count(q.id) as question_count
              from question_sets qs left join questions q on q.question_set_id = qs.id
             where qs.workspace_id = ? group by qs.id, qs.name, qs.status, qs.created_at, qs.created_by
             order by qs.created_at desc, qs.id desc
            """, (rs, row) -> {
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("id", rs.getLong("id"));
            result.put("name", rs.getString("name"));
            result.put("status", rs.getString("status"));
            result.put("questionCount", rs.getInt("question_count"));
            result.put("createdAt", rs.getTimestamp("created_at"));
            result.put("createdBy", rs.getLong("created_by"));
            return result;
        }, workspaceId);
    }

    public Map<String, Object> get(String workspaceId, Long userId, Long questionSetId) {
        access.requireMember(workspaceId, userId);
        JdbcTemplate jdbc = new JdbcTemplate(dataSources.require(workspaceId));
        Map<String, Object> set;
        try {
            set = jdbc.queryForMap("""
                select id, name, status, created_at, created_by
                  from question_sets where id = ? and workspace_id = ?
                """, questionSetId, workspaceId);
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new IllegalArgumentException("question set not found");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", ((Number) set.get("id")).longValue());
        result.put("name", set.get("name"));
        result.put("status", set.get("status"));
        result.put("createdAt", set.get("created_at"));
        result.put("createdBy", ((Number) set.get("created_by")).longValue());
        List<Map<String, Object>> questions = detailQuestions(jdbc, questionSetId);
        result.put("questionCount", questions.size());
        result.put("questions", questions);
        return result;
    }

    private String prompt(int count, List<SourceDocument> documents) {
        StringBuilder context = new StringBuilder();
        for (SourceDocument document : documents) {
            String header = "\n[documentId=" + document.id() + ", documentType=" + document.type() + "]\n";
            int remaining = MAX_CONTEXT_CHARS - context.length();
            if (remaining <= header.length()) break;
            int textBudget = remaining - header.length();
            if (document.text().length() > textBudget) {
                if (textBudget >= TRUNCATED_CONTEXT_MARKER.length()) {
                    int contentLength = textBudget - TRUNCATED_CONTEXT_MARKER.length();
                    context.append(header).append(document.text(), 0, contentLength).append(TRUNCATED_CONTEXT_MARKER);
                } else {
                    context.append(header).append(document.text(), 0, textBudget);
                }
                break;
            }
            context.append(header).append(document.text());
        }
        return """
            You generate interview questions. Return only one valid JSON array, with no Markdown or explanation.
            Generate %d questions. Each object must contain title, questionType, difficulty, referenceAnswer,
            followUps (array of strings), and sourceCitations (array of objects with documentId and documentType).
            questionType must be TECHNICAL, PROJECT, SCENARIO, or BEHAVIORAL.
            difficulty must be BEGINNER, INTERMEDIATE, or ADVANCED. referenceAnswer must be non-empty.
            sourceCitations may only reference the documentId and documentType values shown below.
            Use facts from these workspace documents and mention document IDs in citations.
            Workspace documents
            %s
            """.formatted(count, context);
    }

    private Long insertQuestionSet(JdbcTemplate jdbc, String workspaceId, Long userId, String name) {
        KeyHolder holder = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var statement = connection.prepareStatement("insert into question_sets (workspace_id, name, status, created_by) values (?, ?, 'READY', ?)", Statement.RETURN_GENERATED_KEYS);
            statement.setString(1, workspaceId);
            statement.setString(2, name);
            statement.setLong(3, userId);
            return statement;
        }, holder);
        if (holder.getKey() == null) throw new IllegalStateException("question set id was not generated");
        return holder.getKey().longValue();
    }

    private Long insertQuestion(JdbcTemplate jdbc, Long setId, Long userId, GeneratedQuestion question) {
        KeyHolder holder = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var statement = connection.prepareStatement("""
                insert into questions (question_set_id, title, question_type, difficulty, reference_answer,
                    follow_up_questions, source_citations, created_by)
                values (?, ?, ?, ?, ?, ?, ?, ?)
                """, Statement.RETURN_GENERATED_KEYS);
            statement.setLong(1, setId);
            statement.setString(2, question.title());
            statement.setString(3, question.questionType());
            statement.setString(4, question.difficulty());
            statement.setString(5, question.referenceAnswer());
            statement.setString(6, writeJson(question.followUps()));
            statement.setString(7, writeJson(question.sourceCitations()));
            statement.setLong(8, userId);
            return statement;
        }, holder);
        if (holder.getKey() == null) throw new IllegalStateException("question id was not generated");
        return holder.getKey().longValue();
    }

    private List<Map<String, Object>> detailQuestions(JdbcTemplate jdbc, Long setId) {
        return jdbc.query("""
            select id, title, question_type, difficulty, reference_answer, follow_up_questions, source_citations
              from questions where question_set_id = ? order by id
            """, (rs, row) -> {
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("id", rs.getLong("id"));
            result.put("title", rs.getString("title"));
            result.put("questionType", rs.getString("question_type"));
            result.put("difficulty", rs.getString("difficulty"));
            result.put("referenceAnswer", rs.getString("reference_answer"));
            result.put("followUps", readJsonArray(rs.getString("follow_up_questions")));
            result.put("sourceCitations", readJsonAnyArray(rs.getString("source_citations")));
            // Keep the original generator field names available to existing callers.
            result.put("question_type", result.get("questionType"));
            result.put("reference_answer", result.get("referenceAnswer"));
            result.put("follow_up_questions", result.get("followUps"));
            result.put("source_citations", result.get("sourceCitations"));
            return result;
        }, setId);
    }

    private List<GeneratedQuestion> parseAndValidate(String output, List<SourceDocument> documents, int expectedCount) {
        try {
            JsonNode root = objectMapper.readTree(output == null ? "" : output.trim());
            if (root == null || !root.isArray()) throw new IllegalArgumentException("model output must be a JSON array");
            Map<Long, String> documentTypes = new java.util.HashMap<>();
            documents.forEach(document -> documentTypes.put(document.id(), document.type()));
            List<GeneratedQuestion> result = new ArrayList<>();
            for (JsonNode node : root) {
                String title = required(node, "title");
                String questionType = required(node, "questionType").toUpperCase(Locale.ROOT);
                String difficulty = required(node, "difficulty").toUpperCase(Locale.ROOT);
                String referenceAnswer = required(node, "referenceAnswer");
                if (!QUESTION_TYPES.contains(questionType)) throw new IllegalArgumentException("invalid questionType");
                if (!DIFFICULTIES.contains(difficulty)) throw new IllegalArgumentException("invalid difficulty");
                JsonNode followUpsNode = node.path("followUps");
                if (!followUpsNode.isArray()) throw new IllegalArgumentException("followUps must be an array");
                List<String> followUps = new ArrayList<>();
                for (JsonNode item : followUpsNode) {
                    String followUp = item.asText("").trim();
                    if (!followUp.isBlank()) followUps.add(followUp);
                }
                JsonNode citationsNode = node.path("sourceCitations");
                if (!citationsNode.isArray()) throw new IllegalArgumentException("sourceCitations must be an array");
                List<Map<String, Object>> citations = new ArrayList<>();
                for (JsonNode citation : citationsNode) {
                    if (!citation.isObject() || !citation.has("documentId")) throw new IllegalArgumentException("source citations require documentId and documentType");
                    long documentId = citation.path("documentId").asLong(-1);
                    String documentType = required(citation, "documentType").toUpperCase(Locale.ROOT);
                    if (!documentTypes.containsKey(documentId) || !documentTypes.get(documentId).equals(documentType)) {
                        throw new IllegalArgumentException("source citation references a document outside this workspace context");
                    }
                    Map<String, Object> mapped = objectMapper.convertValue(citation, new TypeReference<>() {});
                    mapped.put("documentId", documentId);
                    mapped.put("documentType", documentType);
                    citations.add(mapped);
                }
                result.add(new GeneratedQuestion(title, questionType, difficulty, referenceAnswer, followUps, citations));
            }
            if (result.size() != expectedCount) {
                throw new IllegalArgumentException("模型返回的题目数量与请求数量不一致，请重试");
            }
            return result;
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalArgumentException("model output must be a valid JSON array", ex);
        }
    }

    private String required(JsonNode node, String field) {
        String value = node.path(field).asText("").trim();
        if (value.isBlank()) throw new IllegalArgumentException(field + " is required and cannot be empty");
        return value;
    }

    private List<String> readJsonArray(String value) {
        try { return objectMapper.readValue(value == null ? "[]" : value, new TypeReference<>() {}); }
        catch (Exception ignored) { return List.of(); }
    }

    private List<Object> readJsonAnyArray(String value) {
        try { return objectMapper.readValue(value == null ? "[]" : value, new TypeReference<>() {}); }
        catch (Exception ignored) { return List.of(); }
    }

    private String writeJson(Object value) {
        try { return objectMapper.writeValueAsString(value); }
        catch (Exception ex) { throw new IllegalStateException("unable to serialize question metadata", ex); }
    }

    private record SourceDocument(Long id, String type, String text) {}
    private record GeneratedQuestion(String title, String questionType, String difficulty, String referenceAnswer,
                                     List<String> followUps, List<Map<String, Object>> sourceCitations) {}
}
