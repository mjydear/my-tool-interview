package com.myinterview.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.myinterview.cache.QuestionCache;
import com.myinterview.domain.Models;
import com.myinterview.integration.EventPublisher;
import com.myinterview.integration.NotificationService;
import com.myinterview.integration.VectorIndexService;
import com.myinterview.repository.QuestionMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Question-bank use cases.
 *
 * <p>A question belongs to its author even after publication.  An edit always
 * returns it to a private DRAFT, and publication is a request for moderation:
 * DRAFT/REJECTED -> PENDING -> APPROVED or REJECTED.  That prevents changed
 * content from becoming public before an administrator has reviewed it.</p>
 */
@Service
public class QuestionService {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(QuestionService.class);
    private static final String DRAFT = "DRAFT";
    private static final String PENDING = "PENDING";
    private static final String APPROVED = "APPROVED";
    private static final String REJECTED = "REJECTED";
    private static final String DEFAULT_ANSWER = "Demo answer: connect the concept to a project example.";
    private static final String DEFAULT_EXPLANATION = "AI will add a beginner-friendly explanation when configured.";
    private static final int CONTENT_MAX_LENGTH = 10_000;
    private static final int MAX_IMPORTED_QUESTIONS = 100;
    private static final Pattern MARKDOWN_HEADING = Pattern.compile("^(#{1,6})\\s+(.+?)\\s*$");

    private final Map<Long, Models.Question> demoData = new ConcurrentHashMap<>();
    private final AtomicLong demoIds = new AtomicLong();
    private final QuestionMapper mapper;
    private final boolean demoMode;
    private final EventPublisher events;
    private final VectorIndexService index;
    private final QuestionCache cache;
    private final OutboxEventService outbox;
    private final TransactionTemplate transactions;
    private final ObjectMapper objectMapper;
    private final NotificationService notification;
    private final UserService userService;

    public QuestionService(QuestionMapper mapper,
                           @Value("${app.demo-mode:true}") boolean demoMode,
                           EventPublisher events,
                           VectorIndexService index,
                           QuestionCache cache,
                           OutboxEventService outbox,
                           PlatformTransactionManager transactionManager,
                           ObjectMapper objectMapper,
                           NotificationService notification,
                           UserService userService) {
        this.mapper = mapper;
        this.demoMode = demoMode;
        this.events = events;
        this.index = index;
        this.cache = cache;
        this.outbox = outbox;
        this.transactions = new TransactionTemplate(transactionManager);
        this.objectMapper = objectMapper;
        this.notification = notification;
        this.userService = userService;
        if (demoMode) {
            seedDemo(null, "What is Spring Boot?", "Spring Boot simplifies Spring application setup.", "Auto configuration, starters and embedded servers.", "BEGINNER");
            seedDemo(null, "What Redis data structures do you know?", "String, Hash, List, Set and ZSet.", "Use them for caching, counters and locks.", "INTERMEDIATE");
            seedDemo(null, "How does Kafka provide reliable delivery?", "Replicas, acknowledgements and committed offsets.", "Explain replicas, acks and offsets.", "ADVANCED");
        }
    }

    /** Returns the caller's own questions plus only approved public questions. */
    public List<Models.Question> list(Long userId, boolean includePublic) {
        requireOwnerId(userId);
        return cache.getList(userId, includePublic, () -> {
            if (demoMode) {
                return demoData.values().stream()
                        .filter(q -> isOwnedBy(q, userId) || (includePublic && isPublic(q)))
                        .sorted((left, right) -> right.updatedAt().compareTo(left.updatedAt()))
                        .toList();
            }
            return mapper.findVisible(userId, includePublic).stream().map(this::toModel).toList();
        });
    }

    /** Administrators use this queue to decide whether a publication is public. */
    public List<Models.Question> listPending() {
        if (demoMode) {
            return demoData.values().stream()
                    .filter(q -> q.published() && PENDING.equals(q.reviewStatus()))
                    .sorted((left, right) -> left.updatedAt().compareTo(right.updatedAt()))
                    .toList();
        }
        return mapper.findPending().stream().map(this::toModel).toList();
    }

    public Models.Question create(Long ownerId, String title, String answer,
                                  String explanation, String tags, String difficulty) {
        requireOwnerId(ownerId);
        QuestionInput input = normalizeInput(title, answer, explanation, tags, difficulty);
        Models.Question created;
        if (demoMode) {
            created = createDemo(ownerId, input, Instant.now());
            publishDemo("question.created", created);
        } else {
            created = inTransaction(() -> insertDraft(ownerId, input, Instant.now(), "question.created"));
        }
        afterWrite(created);
        return created;
    }

    /**
     * Splits a Markdown file into question-heading blocks.  A lone document
     * H1 followed by repeated H2 questions therefore imports the H2 blocks,
     * while several H1s remain independent questions.  Heading-free content
     * retains the old one-question import behavior.
     */
    public List<Models.Question> importMarkdown(Long ownerId, String markdown) {
        requireOwnerId(ownerId);
        List<MarkdownBlock> blocks = parseMarkdown(markdown);
        if (blocks.size() > MAX_IMPORTED_QUESTIONS) {
            throw new IllegalArgumentException("a Markdown import can contain at most " + MAX_IMPORTED_QUESTIONS + " questions");
        }
        List<QuestionInput> inputs = blocks.stream()
                .map(block -> normalizeInput(block.title(), null, block.explanation(), "markdown", "BEGINNER"))
                .toList();

        List<Models.Question> created;
        if (demoMode) {
            Instant now = Instant.now();
            created = new ArrayList<>();
            for (QuestionInput input : inputs) {
                Models.Question question = createDemo(ownerId, input, now);
                created.add(question);
                publishDemo("question.created", question);
            }
        } else {
            created = inTransaction(() -> {
                Instant now = Instant.now();
                List<Models.Question> questions = new ArrayList<>();
                for (QuestionInput input : inputs) {
                    questions.add(insertDraft(ownerId, input, now, "question.created"));
                }
                return List.copyOf(questions);
            });
        }
        created.forEach(this::afterWrite);
        return List.copyOf(created);
    }

    /** Only the original author may edit; all edits become a private draft. */
    public Models.Question update(Long id, Long ownerId, String title, String answer,
                                  String explanation, String tags, String difficulty) {
        requireOwnerId(ownerId);
        QuestionInput input = normalizeInput(title, answer, explanation, tags, difficulty);
        Models.Question updated;
        if (demoMode) {
            Models.Question existing = requireOwned(id, ownerId);
            updated = new Models.Question(existing.id(), existing.ownerId(), input.title(), input.answer(),
                    input.explanation(), input.tags(), input.difficulty(), false, DRAFT, null,
                    existing.createdAt(), Instant.now());
            demoData.put(id, updated);
            publishDemo("question.updated", updated);
        } else {
            updated = inTransaction(() -> {
                // The UPDATE condition is the authorization boundary even if a caller races another request.
                var row = new QuestionMapper.QuestionRow();
                row.setId(id);
                row.setOwnerId(ownerId);
                row.setTitle(input.title());
                row.setAnswer(input.answer());
                row.setExplanation(input.explanation());
                row.setTags(input.tags());
                row.setDifficulty(input.difficulty());
                row.setUpdatedAt(Instant.now());
                if (mapper.updateOwned(row) == 0) throw new IllegalArgumentException("question not found");
                Models.Question stored = toModel(mapper.findById(id));
                outbox.append("QUESTION", stored.id(), "question.updated", eventPayload(stored));
                return stored;
            });
        }
        afterWrite(updated);
        return updated;
    }

    /** Submits a private draft (or a corrected rejection) to the admin queue. */
    public Models.Question publish(Long id, Long ownerId) {
        requireOwnerId(ownerId);
        Models.Question submitted;
        if (demoMode) {
            Models.Question existing = requireOwned(id, ownerId);
            ensurePublishable(existing);
            submitted = copy(existing, true, PENDING, null, Instant.now());
            demoData.put(id, submitted);
            publishDemo("question.publication_requested", submitted);
        } else {
            submitted = inTransaction(() -> {
                // Verify ownership for a useful client error; the conditional update remains authoritative.
                Models.Question existing = requireOwned(id, ownerId);
                ensurePublishable(existing);
                if (mapper.requestPublication(id, ownerId, Instant.now()) == 0) {
                    throw new IllegalStateException("question can no longer be submitted for review");
                }
                Models.Question stored = toModel(mapper.findById(id));
                outbox.append("QUESTION", stored.id(), "question.publication_requested", eventPayload(stored));
                return stored;
            });
        }
        afterWrite(submitted);
        return submitted;
    }

    /** An administrator can decide a pending submission exactly once. */
    public Models.Question review(Long id, String status, String comment) {
        String normalizedStatus = normalizeReviewStatus(status);
        String normalizedComment = normalizeReviewComment(comment, normalizedStatus);
        boolean approved = APPROVED.equals(normalizedStatus);
        Models.Question reviewed;
        if (demoMode) {
            Models.Question existing = require(id);
            ensurePending(existing);
            reviewed = copy(existing, approved, normalizedStatus, normalizedComment, Instant.now());
            demoData.put(id, reviewed);
            publishDemo("question.reviewed", reviewed);
        } else {
            reviewed = inTransaction(() -> {
                if (mapper.reviewPending(id, approved, normalizedStatus, normalizedComment, Instant.now()) == 0) {
                    throw new IllegalStateException("question is not awaiting review");
                }
                Models.Question stored = toModel(mapper.findById(id));
                outbox.append("QUESTION", stored.id(), "question.reviewed", eventPayload(stored));
                return stored;
            });
        }
        afterWrite(reviewed);
        notifyReviewResult(reviewed);
        return reviewed;
    }

    public Models.Question require(Long id) {
        requireQuestionId(id);
        Models.Question question = cache.getQuestion(id, () -> {
            if (demoMode) return demoData.get(id);
            var row = mapper.findById(id);
            return row == null ? null : toModel(row);
        });
        if (question == null) throw new IllegalArgumentException("question not found");
        return question;
    }

    /**
     * Re-indexes every approved public question (used after enabling search or
     * after an index outage). Returns how many questions were written.
     */
    public int reindexPublic() {
        List<Models.Question> approved = demoMode
                ? demoData.values().stream().filter(this::isPublic).toList()
                : mapper.findVisible(null, true).stream().map(this::toModel).toList();
        approved.forEach(this::syncSearchIndex);
        return approved.size();
    }

    private Models.Question requireOwned(Long id, Long ownerId) {
        requireQuestionId(id);
        requireOwnerId(ownerId);
        Models.Question question;
        if (demoMode) {
            question = demoData.get(id);
        } else {
            QuestionMapper.QuestionRow row = mapper.findOwned(id, ownerId);
            question = row == null ? null : toModel(row);
        }
        if (question == null || !isOwnedBy(question, ownerId)) throw new IllegalArgumentException("question not found");
        return question;
    }

    private Models.Question createDemo(Long ownerId, QuestionInput input, Instant now) {
        long id = demoIds.incrementAndGet();
        Models.Question question = new Models.Question(id, ownerId, input.title(), input.answer(),
                input.explanation(), input.tags(), input.difficulty(), false, DRAFT, null, now, now);
        demoData.put(id, question);
        return question;
    }

    private Models.Question insertDraft(Long ownerId, QuestionInput input, Instant now, String eventType) {
        var row = new QuestionMapper.QuestionRow();
        row.setOwnerId(ownerId);
        row.setTitle(input.title());
        row.setAnswer(input.answer());
        row.setExplanation(input.explanation());
        row.setTags(input.tags());
        row.setDifficulty(input.difficulty());
        row.setPublished(false);
        row.setReviewStatus(DRAFT);
        row.setReviewComment(null);
        row.setCreatedAt(now);
        row.setUpdatedAt(now);
        mapper.insert(row);
        Models.Question stored = toModel(row);
        outbox.append("QUESTION", stored.id(), eventType, eventPayload(stored));
        return stored;
    }

    private Models.Question seedDemo(Long owner, String title, String answer,
                                     String explanation, String difficulty) {
        long id = demoIds.incrementAndGet();
        Instant now = Instant.now();
        Models.Question question = new Models.Question(id, owner, title, answer, explanation, "[\"preset\"]",
                difficulty, true, APPROVED, null, now, now);
        demoData.put(id, question);
        return question;
    }

    private Models.Question copy(Models.Question question, boolean published,
                                 String status, String comment, Instant updated) {
        return new Models.Question(question.id(), question.ownerId(), question.title(), question.answer(),
                question.explanation(), question.tags(), question.difficulty(), published, status, comment,
                question.createdAt(), updated);
    }

    private Models.Question toModel(QuestionMapper.QuestionRow row) {
        return new Models.Question(row.getId(), row.getOwnerId(), row.getTitle(), row.getAnswer(),
                row.getExplanation(), row.getTags(), row.getDifficulty(), row.isPublished(),
                row.getReviewStatus(), row.getReviewComment(), row.getCreatedAt(), row.getUpdatedAt());
    }

    private <T> T inTransaction(Supplier<T> work) {
        T result = transactions.execute(status -> work.get());
        if (result == null) throw new IllegalStateException("question transaction did not return a result");
        return result;
    }

    private void afterWrite(Models.Question question) {
        try {
            cache.invalidateQuestion(question.id());
            syncSearchIndex(question);
        } catch (RuntimeException error) {
            // Post-write cache invalidation and search-index sync are best-effort
            // side effects; a failure must not fail the already-committed write.
            log.warn("post-write cache/index sync failed for question {}", question.id(), error);
        }
    }

    /**
     * Notifies the question author about the review outcome. Runs after the
     * review transaction has committed (afterWrite), so a failed send can never
     * roll back an already-applied review; like afterWrite it is best-effort.
     * The demo mode and the SMTP-disabled profile both inject a Noop
     * implementation, so this call is safe even when no mail backend exists.
     */
    private void notifyReviewResult(Models.Question reviewed) {
        try {
            String recipient = ownerEmail(reviewed);
            if (recipient == null) {
                log.debug("no email on file for question owner {}, skipping review notification", reviewed.ownerId());
                return;
            }
            boolean approved = APPROVED.equals(reviewed.reviewStatus());
            String subject = approved
                    ? "【题目审核】您的题目《" + reviewed.title() + "》已通过审核"
                    : "【题目审核】您的题目《" + reviewed.title() + "》未通过审核";
            notification.sendEmail(recipient, subject, reviewEmailText(reviewed, approved));
        } catch (RuntimeException error) {
            log.warn("review notification failed for question {}", reviewed.id(), error);
        }
    }

    private String ownerEmail(Models.Question question) {
        if (question.ownerId() == null) return null;
        Models.User owner = userService.find(question.ownerId());
        return owner == null ? null : owner.email();
    }

    private String reviewEmailText(Models.Question reviewed, boolean approved) {
        StringBuilder text = new StringBuilder();
        text.append("您好：\n\n");
        text.append("您在题库中提交的题目《").append(reviewed.title()).append("》");
        text.append(approved
                ? "已通过审核，现已公开到公共题库。\n\n"
                : "未通过审核，请根据下面的意见修改后重新提交审核。\n\n");
        if (reviewed.reviewComment() != null && !reviewed.reviewComment().isBlank()) {
            text.append("审核意见：").append(reviewed.reviewComment()).append("\n\n");
        }
        text.append("—— 面试训练工作台");
        return text.toString();
    }

    private void syncSearchIndex(Models.Question question) {
        if (isPublic(question)) {
            Map<String, Object> metadata = new java.util.LinkedHashMap<>();
            metadata.put("difficulty", question.difficulty());
            metadata.put("ownerId", question.ownerId());
            metadata.put("title", question.title());
            index.upsert("question", String.valueOf(question.id()), question.title() + "\n"
                            + question.answer() + "\n" + question.explanation(),
                    metadata);
        } else {
            index.delete("question", String.valueOf(question.id()));
        }
    }

    private void publishDemo(String eventType, Models.Question question) {
        if (demoMode) events.publish(eventType, eventPayload(question));
    }

    private Map<String, Object> eventPayload(Models.Question question) {
        Map<String, Object> payload = new java.util.LinkedHashMap<>();
        payload.put("questionId", question.id());
        payload.put("ownerId", question.ownerId());
        payload.put("title", question.title());
        payload.put("difficulty", question.difficulty());
        payload.put("published", question.published());
        payload.put("reviewStatus", question.reviewStatus());
        payload.put("updatedAt", question.updatedAt().toString());
        return payload;
    }

    private QuestionInput normalizeInput(String title, String answer, String explanation,
                                         String tags, String difficulty) {
        String normalizedTitle = requiredText(title, "title", 500);
        // 10,000 Unicode characters stay below the byte capacity of the
        // legacy TEXT schema as well as the production MEDIUMTEXT schema.
        String normalizedAnswer = optionalText(answer, "answer", CONTENT_MAX_LENGTH);
        String normalizedExplanation = optionalText(explanation, "explanation", CONTENT_MAX_LENGTH);
        return new QuestionInput(normalizedTitle,
                normalizedAnswer == null ? DEFAULT_ANSWER : normalizedAnswer,
                normalizedExplanation == null ? DEFAULT_EXPLANATION : normalizedExplanation,
                normalizeTags(tags), normalizeDifficulty(difficulty));
    }

    private String normalizeDifficulty(String difficulty) {
        String value = optionalText(difficulty, "difficulty", 32);
        if (value == null) return "BEGINNER";
        return switch (value.toUpperCase(Locale.ROOT)) {
            case "BEGINNER", "EASY", "JUNIOR", "\u521d\u7ea7" -> "BEGINNER";
            case "INTERMEDIATE", "MID", "MEDIUM", "\u4e2d\u7ea7" -> "INTERMEDIATE";
            case "ADVANCED", "HARD", "SENIOR", "\u9ad8\u7ea7" -> "ADVANCED";
            default -> throw new IllegalArgumentException("difficulty must be BEGINNER, INTERMEDIATE, or ADVANCED");
        };
    }

    /** Accept comma-separated tags or a JSON string array and store canonical JSON. */
    private String normalizeTags(String tags) {
        String value = optionalText(tags, "tags", 1_000);
        if (value == null) return "[]";
        List<String> rawTags = new ArrayList<>();
        if (value.startsWith("[")) {
            try {
                JsonNode json = objectMapper.readTree(value);
                if (!json.isArray()) throw new IllegalArgumentException("tags JSON must be an array of strings");
                for (JsonNode item : json) {
                    if (!item.isTextual()) throw new IllegalArgumentException("tags JSON must contain only strings");
                    rawTags.add(item.asText());
                }
            } catch (JsonProcessingException error) {
                throw new IllegalArgumentException("tags must be comma-separated text or a JSON string array");
            }
        } else {
            for (String item : value.split(",")) rawTags.add(item);
        }

        LinkedHashSet<String> unique = new LinkedHashSet<>();
        for (String item : rawTags) {
            String clean = item == null ? "" : item.trim();
            if (clean.isEmpty()) continue;
            if (clean.getBytes(StandardCharsets.UTF_8).length > 100) {
                throw new IllegalArgumentException("each tag must be at most 100 UTF-8 bytes");
            }
            unique.add(clean);
            if (unique.size() > 20) throw new IllegalArgumentException("at most 20 tags are allowed");
        }
        try {
            String json = objectMapper.writeValueAsString(List.copyOf(unique));
            if (json.getBytes(StandardCharsets.UTF_8).length > 1_000) throw new IllegalArgumentException("tags are too long");
            return json;
        } catch (JsonProcessingException error) {
            throw new IllegalStateException("cannot serialize tags", error);
        }
    }

    private String normalizeReviewStatus(String status) {
        String value = requiredText(status, "review status", 32).toUpperCase(Locale.ROOT);
        if (!APPROVED.equals(value) && !REJECTED.equals(value)) {
            throw new IllegalArgumentException("review status must be APPROVED or REJECTED");
        }
        return value;
    }

    private String normalizeReviewComment(String comment, String status) {
        String value = optionalText(comment, "review comment", 2_000);
        if (REJECTED.equals(status) && value == null) {
            throw new IllegalArgumentException("a rejection comment is required");
        }
        return value;
    }

    private List<MarkdownBlock> parseMarkdown(String markdown) {
        String document = optionalText(markdown, "markdown", 60_000);
        if (document == null) throw new IllegalArgumentException("markdown must not be blank");
        List<String> lines = document.replace("\r\n", "\n").replace('\r', '\n').lines().toList();
        List<MarkdownHeading> headings = new ArrayList<>();
        for (int lineIndex = 0; lineIndex < lines.size(); lineIndex++) {
            Matcher matcher = MARKDOWN_HEADING.matcher(lines.get(lineIndex));
            if (matcher.matches()) headings.add(new MarkdownHeading(lineIndex, matcher.group(1).length(), matcher.group(2).trim()));
        }
        if (headings.isEmpty()) {
            return List.of(new MarkdownBlock("Imported Markdown question", document));
        }

        int splitLevel = selectQuestionHeadingLevel(headings);
        List<MarkdownHeading> roots = headings.stream()
                .filter(heading -> heading.level() == splitLevel)
                .toList();
        List<MarkdownBlock> blocks = new ArrayList<>();
        for (int index = 0; index < roots.size(); index++) {
            MarkdownHeading heading = roots.get(index);
            int end = index + 1 < roots.size() ? roots.get(index + 1).lineIndex() : lines.size();
            String body = String.join("\n", lines.subList(heading.lineIndex() + 1, end)).trim();
            if (!heading.title().isBlank() && !body.isBlank()) {
                blocks.add(new MarkdownBlock(heading.title(), body));
            }
        }
        if (blocks.isEmpty()) throw new IllegalArgumentException("markdown has no non-blank heading blocks");
        return List.copyOf(blocks);
    }

    private int selectQuestionHeadingLevel(List<MarkdownHeading> headings) {
        for (int level = 1; level <= 6; level++) {
            final int candidate = level;
            long count = headings.stream().filter(heading -> heading.level() == candidate).count();
            if (count >= 2) return level;
        }
        return headings.stream().mapToInt(MarkdownHeading::level).min().orElse(1);
    }

    private void ensurePublishable(Models.Question question) {
        if (question.published() || !(DRAFT.equals(question.reviewStatus()) || REJECTED.equals(question.reviewStatus()))) {
            throw new IllegalStateException("only draft or rejected questions can be submitted for review");
        }
    }

    private void ensurePending(Models.Question question) {
        if (!question.published() || !PENDING.equals(question.reviewStatus())) {
            throw new IllegalStateException("question is not awaiting review");
        }
    }

    private boolean isPublic(Models.Question question) {
        return question.published() && APPROVED.equals(question.reviewStatus());
    }

    private boolean isOwnedBy(Models.Question question, Long ownerId) {
        return question.ownerId() != null && question.ownerId().equals(ownerId);
    }

    private void requireOwnerId(Long ownerId) {
        if (ownerId == null || ownerId <= 0) throw new IllegalArgumentException("authenticated user is required");
    }

    private void requireQuestionId(Long id) {
        if (id == null || id <= 0) throw new IllegalArgumentException("question id must be positive");
    }

    private String requiredText(String value, String field, int maximumLength) {
        String normalized = optionalText(value, field, maximumLength);
        if (normalized == null) throw new IllegalArgumentException(field + " must not be blank");
        return normalized;
    }

    private String optionalText(String value, String field, int maximumLength) {
        if (value == null) return null;
        String normalized = value.trim();
        if (normalized.isEmpty()) return null;
        if (normalized.length() > maximumLength) throw new IllegalArgumentException(field + " is too long");
        return normalized;
    }

    private record QuestionInput(String title, String answer, String explanation, String tags, String difficulty) { }
    private record MarkdownHeading(int lineIndex, int level, String title) { }
    private record MarkdownBlock(String title, String explanation) { }
}
