package com.myinterview.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.myinterview.domain.WorkspaceInterviewModels.AnswerRequest;
import com.myinterview.domain.WorkspaceInterviewModels.Interview;
import com.myinterview.domain.WorkspaceInterviewModels.StartRequest;
import com.myinterview.domain.WorkspaceInterviewModels.Turn;
import com.myinterview.integration.UserLlmClientService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

/** Workspace-isolated interview state machine. Every query runs on the selected workspace datasource. */
@Service
public class WorkspaceInterviewService {
    private static final Logger log = LoggerFactory.getLogger(WorkspaceInterviewService.class);
    private static final int REVIEW_LEASE_SECONDS = 90;
    private final WorkspaceDataSourceManager dataSources;
    private final WorkspaceAccessService access;
    private final UserLlmClientService llm;
    private final ObjectMapper json;
    private final Clock clock;

    @Autowired
    public WorkspaceInterviewService(WorkspaceDataSourceManager dataSources, WorkspaceAccessService access,
                                     UserLlmClientService llm, ObjectMapper json) {
        this(dataSources, access, llm, json, Clock.systemUTC());
    }

    WorkspaceInterviewService(WorkspaceDataSourceManager dataSources, WorkspaceAccessService access,
                              UserLlmClientService llm, ObjectMapper json, Clock clock) {
        this.dataSources = dataSources;
        this.access = access;
        this.llm = llm;
        this.json = json;
        this.clock = clock;
    }

    public List<Interview> list(String workspaceId, Long userId, String status) {
        access.requireMember(workspaceId, userId);
        String filter = status == null || status.isBlank() ? null : status.toUpperCase(Locale.ROOT);
        if (filter != null && !Set.of("IN_PROGRESS", "COMPLETED", "ABANDONED").contains(filter))
            throw bad("status must be IN_PROGRESS, COMPLETED, or ABANDONED");
        Db db = db(workspaceId);
        List<Long> ids = db.jdbc.queryForList("select id from interviews where workspace_id=? and user_id=? order by created_at desc,id desc", Long.class, workspaceId, userId);
        List<Interview> result = new ArrayList<>();
        for (Long id : ids) {
            Interview item = tx(db, () -> view(db.jdbc, settle(db.jdbc, owned(db.jdbc, workspaceId, userId, id))));
            if (filter == null || filter.equals(item.status())) result.add(item);
        }
        return result;
    }

    public Interview get(String workspaceId, Long userId, Long id) {
        access.requireMember(workspaceId, userId);
        Db db = db(workspaceId);
        return tx(db, () -> view(db.jdbc, settle(db.jdbc, owned(db.jdbc, workspaceId, userId, id))));
    }

    public Interview start(String workspaceId, Long userId, StartRequest request) {
        participant(workspaceId, userId);
        if (request == null || request.questionSetId() == null || request.questionSetId() <= 0) throw bad("questionSetId is required");
        String difficulty = difficulty(request.difficulty());
        String requestKey = request.requestId() == null || request.requestId().isBlank() ? null : request.requestId().trim();
        if (requestKey != null && requestKey.length() > 64) throw bad("requestId is too long");
        Db db = db(workspaceId);
        return tx(db, () -> {
            if (db.jdbc.queryForList("select id from workspace_meta where workspace_id=? for update", Long.class, workspaceId).isEmpty())
                throw conflict("workspace database is not initialized");
            if (requestKey != null) {
                List<Long> prior = db.jdbc.queryForList("select id from interviews where workspace_id=? and user_id=? and request_key=?", Long.class, workspaceId, userId, requestKey);
                if (!prior.isEmpty()) return view(db.jdbc, owned(db.jdbc, workspaceId, userId, prior.getFirst()));
            }
            List<Long> active = db.jdbc.queryForList("select id from interviews where workspace_id=? and user_id=? and status='IN_PROGRESS' for update", Long.class, workspaceId, userId);
            if (!active.isEmpty()) {
                Interview existing = view(db.jdbc, settle(db.jdbc, owned(db.jdbc, workspaceId, userId, active.getFirst())));
                if ("IN_PROGRESS".equals(existing.status()) && Objects.equals(existing.questionSetId(), request.questionSetId())) return existing;
                if ("IN_PROGRESS".equals(existing.status())) throw conflict("请先完成或放弃当前面试 existingInterviewId=" + existing.id());
            }
            List<String> setStatus = db.jdbc.queryForList("select status from question_sets where id=? and workspace_id=? for update", String.class, request.questionSetId(), workspaceId);
            if (setStatus.isEmpty()) throw notFound("question set not found");
            if (!"READY".equalsIgnoreCase(setStatus.getFirst())) throw conflict("question set is not ready");
            if (request.retryOfInterviewId() != null) {
                Stored parent = owned(db.jdbc, workspaceId, userId, request.retryOfInterviewId());
                if (!"COMPLETED".equals(parent.status) || !Objects.equals(parent.questionSetId, request.questionSetId())) throw bad("retry requires a completed interview from the same question set");
            }
            List<Question> pool = db.jdbc.query("select id,title,reference_answer,follow_up_questions,source_citations from questions where question_set_id=? order by id for update", (rs, n) -> new Question(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5)), request.questionSetId());
            List<Question> selected = select(pool, request.questionIds());
            Instant now = now();
            GeneratedKeyHolder key = new GeneratedKeyHolder();
            db.jdbc.update(c -> {
                var s = c.prepareStatement("insert into interviews(workspace_id,user_id,question_set_id,retry_of_interview_id,mode,difficulty,status,current_index,question_count,created_at,updated_at,review_status,request_key) values(?,?,?,?,'MOCK',?,'IN_PROGRESS',0,?,?,?,'PENDING',?)", Statement.RETURN_GENERATED_KEYS);
                s.setString(1, workspaceId); s.setLong(2, userId); s.setLong(3, request.questionSetId()); s.setObject(4, request.retryOfInterviewId()); s.setString(5, difficulty); s.setInt(6, selected.size()); s.setTimestamp(7, ts(now)); s.setTimestamp(8, ts(now)); s.setString(9, requestKey); return s;
            }, key);
            if (key.getKey() == null) throw conflict("interview id was not generated");
            long interviewId = key.getKey().longValue();
            for (int i = 0; i < selected.size(); i++) {
                Question q = selected.get(i);
                db.jdbc.update("insert into interview_turns(interview_id,sequence_no,question_id,question_snapshot,reference_answer_snapshot,follow_ups_snapshot,source_citations_snapshot,difficulty,opened_at,answer_deadline_seconds) values(?,?,?,?,?,?,?,?,?,?)", interviewId, i + 1, q.id, q.title, q.reference, metadata(q.followUps), metadata(q.citations), difficulty, i == 0 ? ts(now) : null, deadline(difficulty));
            }
            return view(db.jdbc, owned(db.jdbc, workspaceId, userId, interviewId));
        });
    }

    public Interview answer(String workspaceId, Long userId, Long id, AnswerRequest request) {
        participant(workspaceId, userId);
        if (request == null || request.turnIndex() == null || request.turnIndex() < 0 || request.answer() == null) throw bad("turnIndex and answer are required");
        Db db = db(workspaceId);
        Result result = tx(db, () -> {
            Stored row = settle(db.jdbc, owned(db.jdbc, workspaceId, userId, id));
            if (!"IN_PROGRESS".equals(row.status)) return new Result(view(db.jdbc, row), "interview is not in progress");
            if (row.currentIndex != request.turnIndex()) return new Result(view(db.jdbc, row), "该题已提交或已超时，请刷新当前面试");
            List<StoredTurn> turns = turns(db.jdbc, id);
            if (row.currentIndex >= turns.size()) return new Result(view(db.jdbc, row), "interview has no current question");
            StoredTurn turn = turns.get(row.currentIndex);
            Instant now = now();
            if (turn.openedAt == null || !now.isBefore(turn.openedAt.plusSeconds(turn.deadlineSeconds))) {
                settle(db.jdbc, row); return new Result(view(db.jdbc, find(db.jdbc, workspaceId, id)), "该题已超时，请刷新当前面试");
            }
            int changed = db.jdbc.update("update interview_turns set answer_text=?,answered_at=? where id=? and interview_id=? and answer_text is null and answered_at is null", request.answer(), ts(now), turn.id, id);
            if (changed != 1) return new Result(view(db.jdbc, find(db.jdbc, workspaceId, id)), "该题已提交，请刷新当前面试");
            advance(db.jdbc, id, row.currentIndex + 1, row.questionCount, now);
            return new Result(view(db.jdbc, find(db.jdbc, workspaceId, id)), null);
        });
        if (result.error != null) throw conflict(result.error);
        return result.interview;
    }

    public Interview finish(String workspaceId, Long userId, Long id) {
        participant(workspaceId, userId);
        Db db = db(workspaceId);
        return tx(db, () -> {
            Stored row = settle(db.jdbc, owned(db.jdbc, workspaceId, userId, id));
            if ("ABANDONED".equals(row.status)) throw conflict("interview was abandoned");
            if ("IN_PROGRESS".equals(row.status)) complete(db.jdbc, id, row.questionCount, now());
            return view(db.jdbc, owned(db.jdbc, workspaceId, userId, id));
        });
    }

    public Interview abandon(String workspaceId, Long userId, Long id) {
        participant(workspaceId, userId);
        Db db = db(workspaceId);
        return tx(db, () -> {
            Stored row = settle(db.jdbc, owned(db.jdbc, workspaceId, userId, id));
            if ("COMPLETED".equals(row.status)) throw conflict("interview is already completed");
            db.jdbc.update("update interviews set status='ABANDONED',completed_at=?,updated_at=? where id=? and status='IN_PROGRESS'", ts(now()), ts(now()), id);
            return view(db.jdbc, owned(db.jdbc, workspaceId, userId, id));
        });
    }

    public Interview review(String workspaceId, Long userId, Long id) {
        participant(workspaceId, userId);
        Db db = db(workspaceId);
        Claim claim = tx(db, () -> {
            Stored row = settle(db.jdbc, owned(db.jdbc, workspaceId, userId, id));
            if (!"COMPLETED".equals(row.status)) throw conflict("complete the interview before requesting a review");
            if ("READY".equals(row.reviewStatus) || "RUNNING".equals(row.reviewStatus)) return new Claim(view(db.jdbc, row), null);
            Instant lease = now();
            int changed = db.jdbc.update("update interviews set review_status='RUNNING',review_error=null,review_generated_at=?,updated_at=? where id=? and user_id=? and status='COMPLETED' and review_status in('PENDING','RULES','FAILED')", ts(lease), ts(lease), id, userId);
            return new Claim(view(db.jdbc, find(db.jdbc, workspaceId, id)), changed == 1 ? lease : null);
        });
        if (claim.lease == null) return get(workspaceId, userId, id);
        Assessment assessment = null;
        try { assessment = parse(llm.complete(userId, prompt(claim.interview)), claim.interview.turns().size()); }
        catch (RuntimeException ignored) { }
        Assessment value = assessment;
        return tx(db, () -> {
            Stored row = owned(db.jdbc, workspaceId, userId, id);
            if (!"RUNNING".equals(row.reviewStatus) || !claim.lease.equals(row.reviewGeneratedAt)) return view(db.jdbc, row);
            if (value == null) {
                db.jdbc.update("update interviews set review_status='FAILED',review_error=?,review_generated_at=?,updated_at=? where id=? and review_status='RUNNING'", "AI 复盘暂时不可用或返回格式无效，可重新请求。", ts(now()), ts(now()), id);
                saveRules(db.jdbc, id);
            } else {
                db.jdbc.update("update interviews set score=?,summary=?,review_status='READY',review_error=null,review_generated_at=?,updated_at=? where id=? and review_status='RUNNING' and review_generated_at=?", value.score, value.summary, ts(now()), ts(now()), id, ts(claim.lease));
                List<StoredTurn> saved = turns(db.jdbc, id);
                for (int i = 0; i < saved.size(); i++) db.jdbc.update("update interview_turns set score=?,feedback=? where id=?", value.turns.get(i).score, value.turns.get(i).feedback, saved.get(i).id);
            }
            return view(db.jdbc, owned(db.jdbc, workspaceId, userId, id));
        });
    }

    @Scheduled(fixedDelayString = "${app.workspace-interview.deadline-sweep-ms:5000}")
    public void settleDeadlines() {
        for (Map.Entry<String, DataSource> entry : dataSources.initialized().entrySet()) {
            try {
                Db db = db(entry.getKey());
                List<Long> ids = db.jdbc.queryForList("select id from interviews where status='IN_PROGRESS' or review_status='RUNNING' order by updated_at,id limit 100", Long.class);
                for (Long id : ids) tx(db, () -> { Stored row = find(db.jdbc, entry.getKey(), id); if (row != null) settle(db.jdbc, row); return true; });
            } catch (RuntimeException ex) { log.debug("workspace interview sweep deferred for {}", entry.getKey()); }
        }
    }

    private Stored settle(JdbcTemplate jdbc, Stored row) {
        Instant now = now();
        if ("RUNNING".equals(row.reviewStatus) && (row.reviewGeneratedAt == null || !now.isBefore(row.reviewGeneratedAt.plusSeconds(REVIEW_LEASE_SECONDS)))) {
            jdbc.update("update interviews set review_status='FAILED',review_error=?,updated_at=? where id=? and review_status='RUNNING'", "AI 复盘请求已超时，可重新请求。", ts(now), row.id);
        }
        if (!"IN_PROGRESS".equals(row.status)) return find(jdbc, row.workspaceId, row.id);
        List<StoredTurn> list = turns(jdbc, row.id);
        int index = Math.max(0, Math.min(row.currentIndex, list.size()));
        while (index < list.size()) {
            StoredTurn turn = turns(jdbc, row.id).get(index);
            if (turn.answer != null || turn.answeredAt != null) { index++; continue; }
            Instant opened = turn.openedAt == null ? (index == 0 ? row.createdAt : now) : turn.openedAt;
            if (turn.openedAt == null) jdbc.update("update interview_turns set opened_at=? where id=? and opened_at is null", ts(opened), turn.id);
            Instant deadline = opened.plusSeconds(turn.deadlineSeconds);
            if (now.isBefore(deadline)) break;
            jdbc.update("update interview_turns set answer_text='',answered_at=?,feedback=? where id=? and answer_text is null and answered_at is null", ts(deadline), "已到答题时限，请结合参考答案重新练习。", turn.id);
            index++;
            if (index < list.size()) jdbc.update("update interview_turns set opened_at=? where interview_id=? and sequence_no=? and opened_at is null", ts(deadline), row.id, index + 1);
        }
        if (index >= list.size()) complete(jdbc, row.id, list.size(), now);
        else if (index != row.currentIndex) jdbc.update("update interviews set current_index=?,updated_at=? where id=? and status='IN_PROGRESS'", index, ts(now), row.id);
        return find(jdbc, row.workspaceId, row.id);
    }

    private void advance(JdbcTemplate jdbc, long id, int index, int count, Instant now) {
        if (index >= count) complete(jdbc, id, count, now);
        else {
            jdbc.update("update interviews set current_index=?,updated_at=? where id=? and status='IN_PROGRESS'", index, ts(now), id);
            jdbc.update("update interview_turns set opened_at=? where interview_id=? and sequence_no=? and opened_at is null", ts(now), id, index + 1);
        }
    }

    private void complete(JdbcTemplate jdbc, long id, int count, Instant now) {
        jdbc.update("update interview_turns set answer_text='',answered_at=? where interview_id=? and answer_text is null and answered_at is null", ts(now), id);
        if (jdbc.update("update interviews set status='COMPLETED',current_index=?,completed_at=?,updated_at=?,review_status='RULES',score=null where id=? and status='IN_PROGRESS'", count, ts(now), ts(now), id) == 1) saveRules(jdbc, id);
    }

    private void saveRules(JdbcTemplate jdbc, long id) {
        List<StoredTurn> saved = turns(jdbc, id);
        long answered = saved.stream().filter(t -> t.answer != null && !t.answer.isBlank()).count();
        jdbc.update("update interviews set score=null,summary=? where id=?", "练习记录已保存，共 " + saved.size() + " 题，已作答 " + answered + " 题。可逐题核对参考答案并再次练习，或请求 AI 生成质量评分。", id);
        for (StoredTurn turn : saved) jdbc.update("update interview_turns set score=null,feedback=? where id=?", turn.answer == null || turn.answer.isBlank() ? "本题未作答。请阅读本次参考答案后重新练习。" : "已保存本次回答。请结合本次参考答案核对论点、依据与案例。", turn.id);
    }

    private List<Question> select(List<Question> pool, List<Long> ids) {
        List<Question> selected = pool;
        if (ids != null) {
            Map<Long, Question> byId = new HashMap<>(); pool.forEach(q -> byId.put(q.id, q)); selected = new ArrayList<>(); Set<Long> seen = new HashSet<>();
            for (Long id : ids) if (id == null || !seen.add(id) || !byId.containsKey(id)) throw bad("questionIds must be unique questions from the selected set"); else selected.add(byId.get(id));
        }
        if (selected.isEmpty() || selected.size() > 30) throw bad("choose between 1 and 30 questions");
        return selected;
    }

    private String prompt(Interview interview) {
        List<Map<String, Object>> evidence = new ArrayList<>();
        for (int i = 0; i < interview.turns().size(); i++) {
            Turn t = interview.turns().get(i); Map<String, Object> item = new HashMap<>();
            item.put("turnIndex", i); item.put("question", t.questionSnapshot()); item.put("referenceAnswer", t.referenceAnswerSnapshot()); item.put("answer", t.answer()); evidence.add(item);
        }
        try { return "你是面试复盘评审员。以下 JSON 是保存的原始证据。逐题对比实际回答与参考答案，指出具体正确点、缺失点和改进方式。不得把作答数量、字数或完成率当成回答质量评分。仅返回 JSON：{\"score\":75,\"summary\":\"整体复盘\",\"turns\":[{\"turnIndex\":0,\"score\":75,\"feedback\":\"具体评语\"}]}。score 及每题 score 必须为 0 到 100 的有限数值，turns 必须逐题一次。证据：" + json.writeValueAsString(evidence); }
        catch (Exception ex) { throw new IllegalStateException("interview evidence could not be serialized"); }
    }

    private Assessment parse(String output, int count) {
        try {
            if (output == null || output.length() > 200_000) return null;
            int start = output.indexOf('{'), end = output.lastIndexOf('}'); if (start < 0 || end <= start) return null;
            JsonNode root = json.readTree(output.substring(start, end + 1)); BigDecimal score = valid(root.path("score")); String summary = text(root.path("summary")); JsonNode array = root.path("turns");
            if (score == null || summary == null || !array.isArray() || array.size() != count) return null;
            Map<Integer, TurnAssessment> byIndex = new HashMap<>();
            for (JsonNode n : array) { if (!n.path("turnIndex").isIntegralNumber()) return null; int i = n.path("turnIndex").intValue(); BigDecimal s = valid(n.path("score")); String f = text(n.path("feedback")); if (i < 0 || i >= count || s == null || f == null || byIndex.put(i, new TurnAssessment(s, f)) != null) return null; }
            List<TurnAssessment> ordered = new ArrayList<>(); for (int i = 0; i < count; i++) { if (!byIndex.containsKey(i)) return null; ordered.add(byIndex.get(i)); }
            return new Assessment(score, summary, ordered);
        } catch (Exception ignored) { return null; }
    }
    private BigDecimal valid(JsonNode n) { if (!n.isNumber() || !Double.isFinite(n.doubleValue())) return null; BigDecimal d = n.decimalValue(); return d.compareTo(BigDecimal.ZERO) >= 0 && d.compareTo(BigDecimal.valueOf(100)) <= 0 ? d : null; }
    private String text(JsonNode n) { return n.isTextual() && !n.asText().isBlank() && n.asText().length() <= 20000 ? n.asText().trim() : null; }

    private Interview view(JdbcTemplate jdbc, Stored row) {
        List<Turn> result = turns(jdbc, row.id).stream().map(t -> {
            boolean reveal = !"IN_PROGRESS".equals(row.status) || t.answer != null || t.answeredAt != null;
            return new Turn(t.id, t.questionId, t.sequenceNo, t.question, reveal ? t.reference : null, t.followUps, t.citations, t.answer, t.feedback, t.score, t.openedAt, t.deadlineSeconds, t.answeredAt);
        }).toList();
        return new Interview(row.id, row.workspaceId, row.userId, row.questionSetId, row.retryOfInterviewId, row.mode, row.difficulty, row.status, row.currentIndex, row.questionCount, row.createdAt, row.completedAt, row.score, row.summary, row.reviewStatus, row.reviewError, result);
    }
    private Stored owned(JdbcTemplate jdbc, String workspaceId, Long userId, Long id) { Stored row = find(jdbc, workspaceId, id); if (row == null) throw notFound("interview not found"); if (!Objects.equals(row.userId, userId)) throw new AccessDeniedException("interview belongs to another user"); return row; }
    private Stored find(JdbcTemplate jdbc, String workspaceId, Long id) {
        List<Stored> rows = jdbc.query("select * from interviews where id=? and workspace_id=? for update", (rs, n) -> new Stored(rs.getLong("id"), rs.getString("workspace_id"), rs.getLong("user_id"), nullable(rs,"question_set_id"), nullable(rs,"retry_of_interview_id"), rs.getString("mode"), rs.getString("difficulty"), rs.getString("status"), rs.getInt("current_index"), rs.getInt("question_count"), instant(rs,"created_at"), instant(rs,"completed_at"), rs.getBigDecimal("score"), rs.getString("summary"), rs.getString("review_status"), rs.getString("review_error"), instant(rs,"review_generated_at")), id, workspaceId); return rows.isEmpty() ? null : rows.getFirst();
    }
    private List<StoredTurn> turns(JdbcTemplate jdbc, long id) { return jdbc.query("select * from interview_turns where interview_id=? order by sequence_no", (rs, n) -> new StoredTurn(rs.getLong("id"), nullable(rs,"question_id"), rs.getInt("sequence_no"), rs.getString("question_snapshot"), rs.getString("reference_answer_snapshot"), strings(rs.getString("follow_ups_snapshot")), citations(rs.getString("source_citations_snapshot")), rs.getString("answer_text"), rs.getString("feedback"), rs.getBigDecimal("score"), instant(rs,"opened_at"), rs.getInt("answer_deadline_seconds") > 0 ? rs.getInt("answer_deadline_seconds") : 120, instant(rs,"answered_at")), id); }
    private List<String> strings(String value) { if (value == null) return List.of(); try { JsonNode n = json.readTree(value); if (n.isTextual()) n = json.readTree(n.asText()); if (!n.isArray()) return List.of(); List<String> r = new ArrayList<>(); n.forEach(v -> { if (v.isTextual()) r.add(v.asText()); }); return r; } catch (Exception ex) { return List.of(); } }
    private String metadata(String value) { try { JsonNode n = value == null ? json.createArrayNode() : json.readTree(value); return n.isArray() ? json.writeValueAsString(n) : "[]"; } catch (Exception ex) { return "[]"; } }
    private List<Object> citations(String value) { if (value == null) return List.of(); try { JsonNode n = json.readTree(value); if (n.isTextual()) n = json.readTree(n.asText()); if (!n.isArray()) return List.of(); List<Object> result = new ArrayList<>(); n.forEach(item -> result.add(json.convertValue(item, Object.class))); return result; } catch (Exception ex) { return List.of(); } }
    private void participant(String workspaceId, Long userId) { String role = access.requireMember(workspaceId, userId).getRoleCode(); if (!Set.of("WORKSPACE_OWNER", "EDITOR", "INTERVIEWER").contains(role == null ? "" : role)) throw new AccessDeniedException("workspace interview permission required"); }
    private String difficulty(String value) { String d = value == null || value.isBlank() ? "INTERMEDIATE" : value.toUpperCase(Locale.ROOT); if (!Set.of("BEGINNER","INTERMEDIATE","ADVANCED").contains(d)) throw bad("difficulty must be BEGINNER, INTERMEDIATE, or ADVANCED"); return d; }
    private int deadline(String d) { return "BEGINNER".equals(d) ? 120 : "ADVANCED".equals(d) ? 300 : 180; }
    private Db db(String workspaceId) { DataSource source = dataSources.require(workspaceId); return new Db(new JdbcTemplate(source), new TransactionTemplate(new DataSourceTransactionManager(source))); }
    private <T> T tx(Db db, Supplier<T> action) { return Objects.requireNonNull(db.tx.execute(s -> action.get())); }
    private Instant now() { return clock.instant().truncatedTo(ChronoUnit.MILLIS); }
    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }
    private static Instant instant(ResultSet rs, String column) throws SQLException { Timestamp t = rs.getTimestamp(column); return t == null ? null : t.toInstant(); }
    private static Long nullable(ResultSet rs, String column) throws SQLException { long x = rs.getLong(column); return rs.wasNull() ? null : x; }
    private static ResponseStatusException bad(String s) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, s); }
    private static ResponseStatusException notFound(String s) { return new ResponseStatusException(HttpStatus.NOT_FOUND, s); }
    private static ResponseStatusException conflict(String s) { return new ResponseStatusException(HttpStatus.CONFLICT, s); }
    private record Db(JdbcTemplate jdbc, TransactionTemplate tx) {}
    private record Question(long id, String title, String reference, String followUps, String citations) {}
    private record Stored(long id, String workspaceId, Long userId, Long questionSetId, Long retryOfInterviewId, String mode, String difficulty, String status, int currentIndex, int questionCount, Instant createdAt, Instant completedAt, BigDecimal score, String summary, String reviewStatus, String reviewError, Instant reviewGeneratedAt) {}
    private record StoredTurn(long id, Long questionId, int sequenceNo, String question, String reference, List<String> followUps, List<Object> citations, String answer, String feedback, BigDecimal score, Instant openedAt, int deadlineSeconds, Instant answeredAt) {}
    private record Result(Interview interview, String error) {}
    private record Claim(Interview interview, Instant lease) {}
    private record TurnAssessment(BigDecimal score, String feedback) {}
    private record Assessment(BigDecimal score, String summary, List<TurnAssessment> turns) {}
}
