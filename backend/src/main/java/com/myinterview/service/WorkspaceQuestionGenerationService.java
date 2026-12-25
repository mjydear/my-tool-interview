package com.myinterview.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.myinterview.integration.UserLlmClientService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;

import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class WorkspaceQuestionGenerationService {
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

    public Map<String, Object> generate(String workspaceId, Long userId, int requestedCount) {
        access.requireWrite(workspaceId, userId);
        int count = Math.max(3, Math.min(requestedCount, 30));
        JdbcTemplate jdbc = new JdbcTemplate(dataSources.require(workspaceId));
        List<Map<String, Object>> documents = jdbc.queryForList("""
            select document_type, extracted_text from documents
             where extracted_text is not null and extracted_text <> ''
             order by created_at desc limit 20
            """);
        if (documents.isEmpty()) throw new IllegalStateException("请先上传 JD、简历或面经资料");
        StringBuilder context = new StringBuilder();
        for (Map<String, Object> document : documents) {
            if (context.length() > 28000) break;
            context.append("\n[资料类型] ").append(document.get("document_type"))
                    .append("\n").append(document.get("extracted_text"));
        }
        String prompt = """
            你是岗位面试题生成器。请只返回 JSON 数组，不要 Markdown，不要额外解释。
            每个元素包含 title、questionType、difficulty、referenceAnswer、followUps、sourceCitations。
            questionType 使用 TECHNICAL、PROJECT、SCENARIO、BEHAVIORAL 之一。
            difficulty 使用 BEGINNER、INTERMEDIATE、ADVANCED 之一。
            followUps 是字符串数组，sourceCitations 是资料类型数组。
            请根据以下岗位资料生成 %d 道高质量题目。答案只能使用资料中的事实，缺少事实时写“需要用户补充”。
            岗位资料如下
            %s
            """.formatted(count, context);
        String output = llm.complete(userId, prompt);
        List<GeneratedQuestion> questions = parse(output);
        if (questions.isEmpty()) {
            questions = List.of(new GeneratedQuestion("岗位面试题（AI 生成）", "TECHNICAL", "INTERMEDIATE",
                    output, List.of(), List.of("AI 生成")));
        }
        Long setId = insertQuestionSet(jdbc, workspaceId, userId, "AI 岗位专属题集");
        List<Map<String, Object>> saved = new ArrayList<>();
        for (GeneratedQuestion question : questions) {
            saved.add(insertQuestion(jdbc, setId, userId, question));
        }
        return Map.of("questionSetId", setId, "count", saved.size(), "questions", saved);
    }

    private Long insertQuestionSet(JdbcTemplate jdbc, String workspaceId, Long userId, String name) {
        KeyHolder holder = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var statement = connection.prepareStatement("insert into question_sets (workspace_id, name, status, created_by) values (?, ?, 'READY', ?)", Statement.RETURN_GENERATED_KEYS);
            statement.setString(1, workspaceId); statement.setString(2, name); statement.setLong(3, userId); return statement;
        }, holder);
        if (holder.getKey() == null) throw new IllegalStateException("question set id was not generated");
        return holder.getKey().longValue();
    }

    private Map<String, Object> insertQuestion(JdbcTemplate jdbc, Long setId, Long userId, GeneratedQuestion question) {
        jdbc.update("""
            insert into questions (question_set_id, title, question_type, difficulty, reference_answer,
                follow_up_questions, source_citations, created_by)
            values (?, ?, ?, ?, ?, ?, ?, ?)
            """, setId, question.title(), question.questionType(), question.difficulty(), question.referenceAnswer(),
                writeJson(question.followUps()), writeJson(question.sourceCitations()), userId);
        return jdbc.queryForMap("select id, title, question_type, difficulty, reference_answer, follow_up_questions, source_citations from questions where question_set_id = ? order by id desc limit 1", setId);
    }

    private List<GeneratedQuestion> parse(String output) {
        try {
            int start = output.indexOf('['); int end = output.lastIndexOf(']');
            if (start < 0 || end <= start) return List.of();
            JsonNode root = objectMapper.readTree(output.substring(start, end + 1));
            List<GeneratedQuestion> result = new ArrayList<>();
            for (JsonNode node : root) {
                String title = node.path("title").asText("").trim();
                if (title.isBlank()) continue;
                result.add(new GeneratedQuestion(title, node.path("questionType").asText("TECHNICAL"),
                        node.path("difficulty").asText("INTERMEDIATE"), node.path("referenceAnswer").asText("需要用户补充"),
                        strings(node.path("followUps")), strings(node.path("sourceCitations"))));
            }
            return result;
        } catch (Exception ignored) { return List.of(); }
    }

    private List<String> strings(JsonNode node) {
        List<String> values = new ArrayList<>();
        if (node.isArray()) node.forEach(item -> values.add(item.asText()));
        return values;
    }

    private String writeJson(Object value) {
        try { return objectMapper.writeValueAsString(value); }
        catch (Exception ex) { return "[]"; }
    }

    private record GeneratedQuestion(String title, String questionType, String difficulty, String referenceAnswer,
                                     List<String> followUps, List<String> sourceCitations) {}
}
