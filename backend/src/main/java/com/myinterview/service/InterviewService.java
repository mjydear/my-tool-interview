package com.myinterview.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.myinterview.domain.Models;
import com.myinterview.integration.AiInterviewService;
import com.myinterview.integration.DistributedLockService;
import com.myinterview.repository.InterviewMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * Interview state machine with an in-memory fallback for offline demo mode.
 *
 * <p>Production transitions first lock the owning {@code users} row inside a
 * MySQL transaction. This serializes start, resume, answer, finish, abandon,
 * and scheduler work for one user across application instances. The schema's
 * generated-column unique key is a second, database-level guard against more
 * than one {@code IN_PROGRESS} interview.</p>
 *
 * <p>A question deadline is authoritative on the server. The first question
 * opens at {@code interviews.started_at}; each later question opens only after
 * the preceding one is settled. At its deadline, the server stores a blank
 * answer and advances the interview. The scheduled sweep performs this even
 * while the browser is disconnected, and every request performs the same
 * check so a late client submission can never overwrite a timed-out answer.</p>
 */
@Service
@EnableScheduling
public class InterviewService {
    /** The product uses a fixed ten-question interview; the client cannot override it. */
    public static final int FIXED_QUESTION_COUNT = 10;

    private static final int DEADLINE_BEGINNER_SECONDS = 120;
    private static final int DEADLINE_INTERMEDIATE_SECONDS = 180;
    private static final int DEADLINE_ADVANCED_SECONDS = 300;
    private static final int SWEEP_BATCH_SIZE = 100;
    /** Progress bucket used when no question tag matches a known technology slug. */
    private static final String GENERIC_TECH_SLUG = "综合";
    /** Cross-instance guard for interview start: wait for and hold the per-user distributed lock. */
    private static final Duration START_LOCK_WAIT = Duration.ofSeconds(3);
    private static final Duration START_LOCK_LEASE = Duration.ofSeconds(10);

    private final Map<Long, Models.Interview> demoData = new ConcurrentHashMap<>();
    private final ConcurrentMap<Long, Object> demoUserLocks = new ConcurrentHashMap<>();
    private final ConcurrentMap<Long, Instant> demoOpenedAt = new ConcurrentHashMap<>();
    private final AtomicLong demoIds = new AtomicLong();
    private final QuestionService questions;
    private final InterviewMapper mapper;
    private final AiInterviewService ai;
    private final ObjectMapper objectMapper;
    private final ProgressService progress;
    private final TechKnowledgeService knowledge;
    private final DistributedLockService locks;
    private final boolean demoMode;
    private final TransactionTemplate transactions;

    public InterviewService(QuestionService questions, InterviewMapper mapper,
                            AiInterviewService ai, ObjectMapper objectMapper,
                            PlatformTransactionManager transactionManager,
                            ProgressService progress, TechKnowledgeService knowledge,
                            DistributedLockService locks,
                            @Value("${app.demo-mode:true}") boolean demoMode) {
        this.questions = questions;
        this.mapper = mapper;
        this.ai = ai;
        this.objectMapper = objectMapper;
        this.progress = progress;
        this.knowledge = knowledge;
        this.locks = locks;
        this.demoMode = demoMode;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    /**
     * Starts a new fixed-length session, or returns the user's unfinished
     * session after applying a pending timeout. Keeping the active session is
     * what makes refreshes and later logins resume instead of creating a race.
     */
    public Models.Interview start(Long userId, String mode, String difficulty, int ignoredQuestionCount) {
        String normalizedDifficulty = normalizeDifficulty(difficulty);
        if (demoMode) {
            return withDemoUserLock(userId, () -> startDemo(userId, normalizeMode(mode), normalizedDifficulty));
        }
        return startPersistentWithLock(userId, normalizeMode(mode), normalizedDifficulty);
    }

    /**
     * Cross-instance second guard on top of the MySQL row lock. The distributed
     * lease must outlive the transaction: acquire it first, open the
     * transaction inside, and release only after the commit has happened.
     */
    private Models.Interview startPersistentWithLock(Long userId, String mode, String difficulty) {
        Optional<DistributedLockService.Lease> acquired = locks.tryAcquire("interview:start:" + userId,
                START_LOCK_WAIT, START_LOCK_LEASE);
        if (acquired.isEmpty()) {
            throw new IllegalStateException("a concurrent interview start is in progress for user " + userId + "; retry shortly");
        }
        try (DistributedLockService.Lease lease = acquired.get()) {
            return inTransaction(() -> startPersistent(userId, mode, difficulty));
        }
    }

    /** Accepts only the current question; late answers are converted to a blank timeout submission. */
    public Models.Interview answer(Long id, Long userId, int turnIndex, String answer) {
        if (demoMode) return withDemoUserLock(userId, () -> answerDemo(id, userId, turnIndex, answer));
        return ensureReview(inTransaction(() -> answerPersistent(id, userId, turnIndex, answer)), userId);
    }

    /** Finishes early when requested; a completed interview is returned idempotently. */
    public Models.Interview finish(Long id, Long userId) {
        if (demoMode) return withDemoUserLock(userId, () -> finishDemo(id, userId));
        return ensureReview(inTransaction(() -> finishPersistent(id, userId)), userId);
    }

    public Models.Interview abandon(Long id, Long userId) {
        if (demoMode) return withDemoUserLock(userId, () -> abandonDemo(id, userId));
        return inTransaction(() -> abandonPersistent(id, userId));
    }

    /** Returns an owned interview and moves one expired current question forward if needed. */
    public Models.Interview resume(Long id, Long userId) {
        if (demoMode) return withDemoUserLock(userId, () -> resumeDemo(id, userId));
        return ensureReview(inTransaction(() -> resumePersistent(id, userId)), userId);
    }

    /** Lists only the caller's sessions. This is also a safe resume discovery endpoint. */
    public List<Models.Interview> list(Long userId) {
        if (demoMode) return withDemoUserLock(userId, () -> listDemo(userId));
        return inTransaction(() -> listPersistent(userId)).stream()
                .map(interview -> ensureReview(interview, userId))
                .toList();
    }

    /**
     * Ensures deadline enforcement is independent of a browser timer. Multiple
     * nodes may run this sweep: the per-user database row lock keeps the work
     * serialized and makes duplicate sweeps harmless.
     */
    @Scheduled(fixedDelayString = "${app.interview.deadline-sweep-ms:1000}")
    public void expireTimedOutInterviews() {
        if (demoMode) {
            expireDemoInterviews();
            return;
        }
        expirePersistentInterviews();
    }

    private Models.Interview startPersistent(Long userId, String mode, String difficulty) {
        lockPersistentUser(userId);
        InterviewMapper.InterviewRow active = mapper.findInProgressForUpdate(userId);
        if (active != null) {
            expireCurrentTurn(active, mapper.findTurns(active.getId()), userId, Instant.now());
            InterviewMapper.InterviewRow afterExpiry = requirePersistent(active.getId());
            if ("IN_PROGRESS".equals(afterExpiry.getStatus())) return toModel(afterExpiry);
        }

        List<Models.Question> pool = availableQuestions(userId);
        if (pool.size() < FIXED_QUESTION_COUNT) {
            throw new IllegalStateException("at least 10 visible questions are required to start an interview");
        }

        Instant now = Instant.now();
        var row = new InterviewMapper.InterviewRow();
        row.setUserId(userId);
        row.setMode(mode);
        row.setDifficulty(difficulty);
        row.setQuestionCount(FIXED_QUESTION_COUNT);
        row.setStatus("IN_PROGRESS");
        row.setCurrentIndex(0);
        row.setStartedAt(now);
        row.setUpdatedAt(now);
        mapper.insert(row);

        for (int index = 0; index < FIXED_QUESTION_COUNT; index++) {
            Models.Question question = pool.get(index);
            var turn = new InterviewMapper.TurnRow();
            turn.setInterviewId(row.getId());
            turn.setQuestionId(question.id());
            turn.setSequenceNo(index + 1);
            turn.setQuestionSnapshot(question.title());
            turn.setReferenceAnswerSnapshot(question.answer());
            turn.setExplanationSnapshot(question.explanation());
            turn.setDifficulty(difficulty);
            turn.setAnswerDeadlineSeconds(deadlineSeconds(difficulty));
            // Only the first question starts with the interview. Later turns
            // receive their server timestamp when the preceding turn settles.
            turn.setOpenedAt(index == 0 ? now : null);
            mapper.insertTurn(turn);
        }
        return toModel(row);
    }

    private Models.Interview answerPersistent(Long id, Long userId, int turnIndex, String answer) {
        lockPersistentUser(userId);
        InterviewMapper.InterviewRow row = requireOwnedForUpdate(id, userId);
        List<InterviewMapper.TurnRow> turns = mapper.findTurns(id);
        requireInProgress(row);

        if (expireCurrentTurn(row, turns, userId, Instant.now())) {
            // A request arriving on or after the deadline cannot replace the
            // timeout answer. Return the authoritative, advanced state.
            return toModel(requirePersistent(id));
        }

        int currentIndex = currentIndex(row, turns);
        if (turnIndex != currentIndex) {
            throw new IllegalStateException("only the current question can be answered");
        }
        submitPersistentCurrent(row, turns, userId, currentIndex, normalizeAnswer(answer), Instant.now());
        return toModel(requirePersistent(id));
    }

    private Models.Interview finishPersistent(Long id, Long userId) {
        lockPersistentUser(userId);
        InterviewMapper.InterviewRow row = requireOwnedForUpdate(id, userId);
        if ("COMPLETED".equals(row.getStatus())) return toModel(row);
        requireInProgress(row);

        List<InterviewMapper.TurnRow> turns = mapper.findTurns(id);
        expireCurrentTurn(row, turns, userId, Instant.now());
        row = requireOwnedForUpdate(id, userId);
        if ("COMPLETED".equals(row.getStatus())) return toModel(row);
        requireInProgress(row);
        turns = mapper.findTurns(id);

        Instant now = Instant.now();
        completePersistent(row, turns, userId, now);
        return toModel(requirePersistent(id));
    }

    private Models.Interview abandonPersistent(Long id, Long userId) {
        lockPersistentUser(userId);
        InterviewMapper.InterviewRow row = requireOwnedForUpdate(id, userId);
        requireInProgress(row);
        Instant now = Instant.now();
        if (mapper.abandon(id, userId, now, now) != 1) {
            throw new IllegalStateException("interview state changed; reload and try again");
        }
        return toModel(requirePersistent(id));
    }

    private Models.Interview resumePersistent(Long id, Long userId) {
        lockPersistentUser(userId);
        InterviewMapper.InterviewRow row = requireOwnedForUpdate(id, userId);
        if ("IN_PROGRESS".equals(row.getStatus())) {
            expireCurrentTurn(row, mapper.findTurns(id), userId, Instant.now());
        }
        return toModel(requirePersistent(id));
    }

    private List<Models.Interview> listPersistent(Long userId) {
        lockPersistentUser(userId);
        InterviewMapper.InterviewRow active = mapper.findInProgressForUpdate(userId);
        if (active != null) {
            expireCurrentTurn(active, mapper.findTurns(active.getId()), userId, Instant.now());
        }
        return mapper.findByUser(userId).stream().map(this::toModel).toList();
    }

    /** Returns true only when the deadline closed the current turn. */
    private boolean expireCurrentTurn(InterviewMapper.InterviewRow row,
                                      List<InterviewMapper.TurnRow> turns,
                                      Long userId, Instant now) {
        if (!"IN_PROGRESS".equals(row.getStatus())) return false;
        int currentIndex = currentIndex(row, turns);
        if (currentIndex >= turns.size()) {
            // Repair an old session that reached its final index before the
            // server gained automatic completion behavior.
            completePersistent(row, turns, userId, now);
            return true;
        }

        InterviewMapper.TurnRow current = turns.get(currentIndex);
        Instant openedAt = current.getOpenedAt();
        // Legacy sessions have no persisted per-turn start. Only their first
        // question can safely use started_at; a later legacy question begins
        // when this upgraded server first sees it.
        if (openedAt == null) openedAt = currentIndex == 0 ? row.getStartedAt() : now;
        if (openedAt == null) openedAt = now;
        if (current.getOpenedAt() == null) {
            mapper.openTurnIfMissing(current.getId(), row.getId(), openedAt);
            current.setOpenedAt(openedAt);
        }
        if (!deadlineReached(openedAt, deadlineSeconds(current.getAnswerDeadlineSeconds(), row.getDifficulty()), now)) {
            return false;
        }

        submitPersistentCurrent(row, turns, userId, currentIndex, "", now);
        return true;
    }

    private void submitPersistentCurrent(InterviewMapper.InterviewRow row,
                                         List<InterviewMapper.TurnRow> turns,
                                         Long userId, int currentIndex,
                                         String answer, Instant now) {
        InterviewMapper.TurnRow current = turns.get(currentIndex);
        if (mapper.updateTurnAnswer(current.getId(), row.getId(), answer, now) != 1) {
            throw new IllegalStateException("question was already submitted; reload the interview");
        }

        int nextIndex = currentIndex + 1;
        if (nextIndex >= turns.size()) {
            completePersistent(row, turns, userId, now, currentIndex, answer);
            return;
        }
        if (mapper.advance(row.getId(), userId, currentIndex, nextIndex, now) != 1) {
            throw new IllegalStateException("interview state changed; reload and try again");
        }
        mapper.openTurnIfMissing(turns.get(nextIndex).getId(), row.getId(), now);
    }

    private void completePersistent(InterviewMapper.InterviewRow row,
                                    List<InterviewMapper.TurnRow> turns,
                                    Long userId, Instant now) {
        completePersistent(row, turns, userId, now, -1, null);
    }

    private void completePersistent(InterviewMapper.InterviewRow row,
                                    List<InterviewMapper.TurnRow> turns,
                                    Long userId, Instant now,
                                    int submittedIndex, String submittedAnswer) {
        int score = score(turns, submittedIndex, submittedAnswer);
        if (mapper.complete(row.getId(), userId, score, turns.size(), now, now) != 1) {
            throw new IllegalStateException("interview state changed; reload and try again");
        }
        // Learning progress updates inside the same transaction; a failure here
        // must never block interview completion, so it is swallowed like review
        // generation failures.
        recordProgressSafely(userId, score, turns, submittedIndex, submittedAnswer);
    }

    private void expirePersistentInterviews() {
        for (InterviewMapper.InterviewRow candidate : mapper.findInProgressBatch(SWEEP_BATCH_SIZE)) {
            transactions.executeWithoutResult(status -> {
                Long userId = candidate.getUserId();
                if (userId == null || mapper.lockUser(userId) == null) return;
                InterviewMapper.InterviewRow active = mapper.findInProgressForUpdate(userId);
                if (active != null) {
                    expireCurrentTurn(active, mapper.findTurns(active.getId()), userId, Instant.now());
                }
            });
        }
    }

    private Models.Interview startDemo(Long userId, String mode, String difficulty) {
        Models.Interview active = demoInProgress(userId);
        if (active != null) {
            Models.Interview afterExpiry = expireDemoCurrentTurn(active, Instant.now());
            if ("IN_PROGRESS".equals(afterExpiry.status())) return afterExpiry;
        }

        List<Models.Question> pool = availableQuestions(userId);
        if (pool.isEmpty()) throw new IllegalStateException("at least one demo question is required to start an interview");
        long id = demoIds.incrementAndGet();
        Instant now = Instant.now();
        List<Models.InterviewTurn> turns = new ArrayList<>();
        for (int index = 0; index < FIXED_QUESTION_COUNT; index++) {
            // Demo mode intentionally repeats the deterministic seed pool so
            // it still exercises a real ten-turn state machine offline.
            Models.Question question = pool.get(index % pool.size());
            turns.add(new Models.InterviewTurn(index + 1L, id, question.id(), question.title(), null, null, null));
        }
        Models.Interview interview = new Models.Interview(id, userId, mode, difficulty,
                FIXED_QUESTION_COUNT, 0, "IN_PROGRESS", turns, null, null, null, now, now);
        demoData.put(id, interview);
        demoOpenedAt.put(id, now);
        return interview;
    }

    private Models.Interview answerDemo(Long id, Long userId, int turnIndex, String answer) {
        Models.Interview beforeDeadlineCheck = requireOwnedDemo(id, userId);
        requireInProgress(beforeDeadlineCheck);
        Models.Interview interview = expireDemoCurrentTurn(beforeDeadlineCheck, Instant.now());
        if (interview != beforeDeadlineCheck) return interview;

        int currentIndex = demoCurrentIndex(interview);
        if (turnIndex != currentIndex) throw new IllegalStateException("only the current question can be answered");
        return submitDemoCurrent(interview, currentIndex, normalizeAnswer(answer), Instant.now());
    }

    private Models.Interview finishDemo(Long id, Long userId) {
        Models.Interview interview = requireOwnedDemo(id, userId);
        if ("COMPLETED".equals(interview.status())) return interview;
        requireInProgress(interview);
        interview = expireDemoCurrentTurn(interview, Instant.now());
        if ("COMPLETED".equals(interview.status())) return interview;
        return completeDemo(interview, Instant.now());
    }

    private Models.Interview abandonDemo(Long id, Long userId) {
        Models.Interview interview = requireOwnedDemo(id, userId);
        requireInProgress(interview);
        Instant now = Instant.now();
        Models.Interview abandoned = new Models.Interview(interview.id(), interview.userId(), interview.mode(),
                interview.difficulty(), interview.questionCount(), interview.currentIndex(), "ABANDONED", interview.turns(),
                interview.score(), interview.scoreDimensions(), interview.summary(),
                interview.createdAt(), now);
        demoData.put(id, abandoned);
        demoOpenedAt.remove(id);
        return abandoned;
    }

    private Models.Interview resumeDemo(Long id, Long userId) {
        return expireDemoCurrentTurn(requireOwnedDemo(id, userId), Instant.now());
    }

    private List<Models.Interview> listDemo(Long userId) {
        Models.Interview active = demoInProgress(userId);
        if (active != null) expireDemoCurrentTurn(active, Instant.now());
        return demoData.values().stream()
                .filter(interview -> interview.userId().equals(userId))
                .sorted(Comparator.comparing(Models.Interview::createdAt).reversed()
                        .thenComparing(Models.Interview::id, Comparator.reverseOrder()))
                .toList();
    }

    private void expireDemoInterviews() {
        List<Long> users = demoData.values().stream()
                .filter(interview -> "IN_PROGRESS".equals(interview.status()))
                .map(Models.Interview::userId)
                .distinct()
                .toList();
        for (Long userId : users) {
            withDemoUserLock(userId, () -> {
                Models.Interview active = demoInProgress(userId);
                if (active != null) expireDemoCurrentTurn(active, Instant.now());
                return null;
            });
        }
    }

    /** Returns the same object when still within the deadline; otherwise returns the advanced state. */
    private Models.Interview expireDemoCurrentTurn(Models.Interview interview, Instant now) {
        if (!"IN_PROGRESS".equals(interview.status())) return interview;
        int currentIndex = demoCurrentIndex(interview);
        if (currentIndex >= interview.turns().size()) return completeDemo(interview, now);
        Instant openedAt = demoOpenedAt.getOrDefault(interview.id(), interview.updatedAt());
        if (openedAt == null) openedAt = interview.createdAt();
        if (!deadlineReached(openedAt, deadlineSeconds(interview.difficulty()), now)) return interview;
        return submitDemoCurrent(interview, currentIndex, "", now);
    }

    private Models.Interview submitDemoCurrent(Models.Interview interview, int currentIndex,
                                                String answer, Instant now) {
        List<Models.InterviewTurn> turns = new ArrayList<>(interview.turns());
        Models.InterviewTurn current = turns.get(currentIndex);
        if (current.answer() != null) throw new IllegalStateException("question was already submitted; reload the interview");
        turns.set(currentIndex, new Models.InterviewTurn(current.id(), current.interviewId(), current.questionId(),
                current.question(), answer, current.score(), current.feedback()));
        int nextIndex = currentIndex + 1;
        if (nextIndex >= turns.size()) {
            return completeDemo(interview, turns, now);
        }
        Models.Interview next = new Models.Interview(interview.id(), interview.userId(), interview.mode(),
                interview.difficulty(), interview.questionCount(), nextIndex, "IN_PROGRESS", turns, interview.score(),
                interview.scoreDimensions(), interview.summary(),
                interview.createdAt(), now);
        demoData.put(next.id(), next);
        demoOpenedAt.put(next.id(), now);
        return next;
    }

    private Models.Interview completeDemo(Models.Interview interview, Instant now) {
        return completeDemo(interview, interview.turns(), now);
    }

    private Models.Interview completeDemo(Models.Interview interview, List<Models.InterviewTurn> turns, Instant now) {
        int score = scoreDemo(turns);
        ReviewResult review = ruleReview(interview.mode() == null ? "综合面试" : interview.mode(), score);
        Models.Interview completed = new Models.Interview(interview.id(), interview.userId(), interview.mode(),
                interview.difficulty(), interview.questionCount(), turns.size(), "COMPLETED", turns, score,
                review.dimensionsJson(), review.summary(),
                interview.createdAt(), now);
        demoData.put(completed.id(), completed);
        demoOpenedAt.remove(completed.id());
        // Demo mode mirrors the persistent completion point: progress tracking
        // must never block completion, so failures are swallowed.
        recordProgressSafelyDemo(completed.userId(), score, turns);
        return completed;
    }

    private Models.Interview demoInProgress(Long userId) {
        return demoData.values().stream()
                .filter(interview -> interview.userId().equals(userId) && "IN_PROGRESS".equals(interview.status()))
                .findFirst()
                .orElse(null);
    }

    private Models.Interview requireOwnedDemo(Long id, Long userId) {
        Models.Interview interview = demoData.get(id);
        if (interview == null || !interview.userId().equals(userId)) {
            // Do not disclose whether an interview id exists for another user.
            throw new IllegalArgumentException("interview not found");
        }
        return interview;
    }

    private InterviewMapper.InterviewRow requireOwnedForUpdate(Long id, Long userId) {
        InterviewMapper.InterviewRow row = mapper.findOwnedForUpdate(id, userId);
        if (row == null) throw new IllegalArgumentException("interview not found");
        return row;
    }

    private InterviewMapper.InterviewRow requirePersistent(Long id) {
        InterviewMapper.InterviewRow row = mapper.findById(id);
        if (row == null) throw new IllegalArgumentException("interview not found");
        return row;
    }

    private void lockPersistentUser(Long userId) {
        if (userId == null || mapper.lockUser(userId) == null) throw new IllegalArgumentException("user not found");
    }

    private List<Models.Question> availableQuestions(Long userId) {
        List<Models.Question> pool = new ArrayList<>(questions.list(userId, true));
        pool.sort(Comparator.comparing(Models.Question::id, Comparator.nullsLast(Comparator.naturalOrder())));
        return pool;
    }

    private Models.Interview toModel(InterviewMapper.InterviewRow row) {
        List<Models.InterviewTurn> turns = mapper.findTurns(row.getId()).stream().map(turn ->
                new Models.InterviewTurn(turn.getId(), turn.getInterviewId(), turn.getQuestionId(),
                        turn.getQuestionSnapshot(), turn.getAnswerText(), turn.getScore(), turn.getFeedback()))
                .toList();
        return new Models.Interview(row.getId(), row.getUserId(), row.getMode(), row.getDifficulty(),
                row.getQuestionCount() == null ? turns.size() : row.getQuestionCount(),
                row.getCurrentIndex() == null ? 0 : row.getCurrentIndex(), row.getStatus(), turns,
                row.getScore(), row.getScoreDimensions(), row.getSummary(),
                row.getStartedAt(), row.getUpdatedAt());
    }

    private int currentIndex(InterviewMapper.InterviewRow row, List<InterviewMapper.TurnRow> turns) {
        int index = row.getCurrentIndex() == null ? 0 : row.getCurrentIndex();
        if (index < 0 || index > turns.size()) throw new IllegalStateException("interview has an invalid current question index");
        return index;
    }

    private int demoCurrentIndex(Models.Interview interview) {
        int index = 0;
        while (index < interview.turns().size() && interview.turns().get(index).answer() != null) index++;
        return index;
    }

    private int score(List<InterviewMapper.TurnRow> turns, int submittedIndex, String submittedAnswer) {
        if (turns.isEmpty()) return 0;
        int answered = 0;
        for (int index = 0; index < turns.size(); index++) {
            String answer = index == submittedIndex ? submittedAnswer : turns.get(index).getAnswerText();
            if (answer != null && !answer.isBlank()) answered++;
        }
        return Math.min(100, answered * 100 / turns.size());
    }

    private int scoreDemo(List<Models.InterviewTurn> turns) {
        if (turns.isEmpty()) return 0;
        int answered = (int) turns.stream()
                .filter(turn -> turn.answer() != null && !turn.answer().isBlank())
                .count();
        return Math.min(100, answered * 100 / turns.size());
    }

    private int answeredCount(List<InterviewMapper.TurnRow> turns, int submittedIndex, String submittedAnswer) {
        int answered = 0;
        for (int index = 0; index < turns.size(); index++) {
            String answer = index == submittedIndex ? submittedAnswer : turns.get(index).getAnswerText();
            if (answer != null && !answer.isBlank()) answered++;
        }
        return answered;
    }

    /**
     * Best-effort learning-progress recording after a persistent completion.
     * Runs inside the state-transition transaction but never fails it: every
     * failure is caught and logged as a no-op, mirroring review generation.
     */
    private void recordProgressSafely(Long userId, int score, List<InterviewMapper.TurnRow> turns,
                                      int submittedIndex, String submittedAnswer) {
        try {
            List<String> techSlugs = resolveTechSlugs(turns.stream().map(InterviewMapper.TurnRow::getQuestionId).toList());
            progress.recordInterview(userId, techSlugs, score, answeredCount(turns, submittedIndex, submittedAnswer));
        } catch (RuntimeException ignored) {
            // Progress tracking must never break interview completion.
        }
    }

    /** Best-effort learning-progress recording after a demo completion. */
    private void recordProgressSafelyDemo(Long userId, int score, List<Models.InterviewTurn> turns) {
        try {
            List<String> techSlugs = resolveTechSlugs(turns.stream().map(Models.InterviewTurn::questionId).toList());
            int answered = (int) turns.stream()
                    .filter(turn -> turn.answer() != null && !turn.answer().isBlank())
                    .count();
            progress.recordInterview(userId, techSlugs, score, answered);
        } catch (RuntimeException ignored) {
            // Progress tracking must never break interview completion.
        }
    }

    /**
     * Maps the interview's question ids to technology slugs: each question's
     * tags (a JSON string array) are matched against the published
     * {@code tech_knowledge} slug set. Unmatched interviews fall back to a
     * single generic slug so the overview page always has a data source.
     */
    private List<String> resolveTechSlugs(List<Long> questionIds) {
        Set<String> knownSlugs = new LinkedHashSet<>();
        for (Models.TechKnowledge item : knowledge.list()) {
            if (item.slug() != null && !item.slug().isBlank()) {
                knownSlugs.add(item.slug().toLowerCase(Locale.ROOT));
            }
        }
        Set<String> matched = new LinkedHashSet<>();
        for (Long questionId : questionIds) {
            if (questionId == null) continue;
            Models.Question question;
            try {
                question = questions.require(questionId);
            } catch (RuntimeException ignored) {
                continue; // a deleted question must not block progress tracking
            }
            if (question == null) continue;
            for (String tag : parseTags(question.tags())) {
                String slug = matchSlug(tag, knownSlugs);
                if (slug != null) matched.add(slug);
            }
        }
        if (matched.isEmpty()) matched.add(GENERIC_TECH_SLUG);
        return List.copyOf(matched);
    }

    /** Exact slug match, plus tag-as-prefix (e.g. tag "spring" hits slug "spring-boot"). */
    private String matchSlug(String tag, Set<String> knownSlugs) {
        if (tag == null || tag.isBlank()) return null;
        String lower = tag.trim().toLowerCase(Locale.ROOT);
        if (knownSlugs.contains(lower)) return lower;
        for (String slug : knownSlugs) {
            if (slug.startsWith(lower + "-")) return slug;
        }
        return null;
    }

    /** Parses the questions.tags JSON string array; malformed or missing tags yield no matches. */
    private List<String> parseTags(String tagsJson) {
        if (tagsJson == null || tagsJson.isBlank()) return List.of();
        try {
            JsonNode node = objectMapper.readTree(tagsJson);
            if (!node.isArray()) return List.of();
            List<String> tags = new ArrayList<>();
            for (JsonNode item : node) {
                if (item.isTextual()) tags.add(item.asText());
            }
            return tags;
        } catch (Exception ignored) {
            return List.of();
        }
    }

    private void requireInProgress(InterviewMapper.InterviewRow row) {
        if (!"IN_PROGRESS".equals(row.getStatus())) throw new IllegalStateException("interview is not in progress");
    }

    private void requireInProgress(Models.Interview interview) {
        if (!"IN_PROGRESS".equals(interview.status())) throw new IllegalStateException("interview is not in progress");
    }

    private boolean deadlineReached(Instant openedAt, int deadlineSeconds, Instant now) {
        return !now.isBefore(openedAt.plusSeconds(deadlineSeconds));
    }

    private String normalizeMode(String mode) {
        return mode == null || mode.isBlank() ? "MIXED" : mode.trim();
    }

    private String normalizeDifficulty(String difficulty) {
        if (difficulty == null || difficulty.isBlank()) return "BEGINNER";
        return switch (difficulty.trim().toUpperCase(java.util.Locale.ROOT)) {
            case "BEGINNER", "EASY", "初级" -> "BEGINNER";
            case "INTERMEDIATE", "MID", "中级" -> "INTERMEDIATE";
            case "ADVANCED", "SENIOR", "HARD", "高级" -> "ADVANCED";
            default -> throw new IllegalArgumentException("difficulty must be BEGINNER, INTERMEDIATE, or ADVANCED");
        };
    }

    private int deadlineSeconds(String difficulty) {
        return switch (normalizeDifficulty(difficulty)) {
            case "ADVANCED" -> DEADLINE_ADVANCED_SECONDS;
            case "INTERMEDIATE" -> DEADLINE_INTERMEDIATE_SECONDS;
            default -> DEADLINE_BEGINNER_SECONDS;
        };
    }

    private int deadlineSeconds(Integer storedDeadlineSeconds, String fallbackDifficulty) {
        if (storedDeadlineSeconds == null) return deadlineSeconds(fallbackDifficulty);
        return switch (storedDeadlineSeconds) {
            case DEADLINE_BEGINNER_SECONDS, DEADLINE_INTERMEDIATE_SECONDS, DEADLINE_ADVANCED_SECONDS -> storedDeadlineSeconds;
            default -> deadlineSeconds(fallbackDifficulty);
        };
    }

    private String normalizeAnswer(String answer) {
        return answer == null ? "" : answer;
    }

    private <T> T inTransaction(Supplier<T> work) {
        T result = transactions.execute(status -> work.get());
        if (result == null) throw new IllegalStateException("interview transaction did not return a result");
        return result;
    }

    private <T> T withDemoUserLock(Long userId, Supplier<T> work) {
        if (userId == null) throw new IllegalArgumentException("user not found");
        Object lock = demoUserLocks.computeIfAbsent(userId, ignored -> new Object());
        synchronized (lock) {
            return work.get();
        }
    }

    /**
     * Ensures a completed interview has its review (score dimensions + summary).
     * The review is generated outside the state-transition transaction because
     * it may call the DeepSeek API; any failure degrades to rule-based output.
     */
    private Models.Interview ensureReview(Models.Interview interview, Long userId) {
        if (interview == null || !"COMPLETED".equals(interview.status()) || interview.scoreDimensions() != null) {
            return interview;
        }
        if (demoMode) return interview; // demo mode builds dimensions inside completeDemo
        generateReviewPersistent(interview.id(), userId);
        return toModel(requirePersistent(interview.id()));
    }

    private void generateReviewPersistent(Long id, Long userId) {
        try {
            InterviewMapper.InterviewRow row = mapper.findById(id);
            if (row == null || !"COMPLETED".equals(row.getStatus()) || row.getScoreDimensions() != null) return;
            List<InterviewMapper.TurnRow> turns = mapper.findTurns(id);
            ReviewResult review = buildReview(row, turns);
            mapper.updateReview(id, userId, review.dimensionsJson(), review.summary(), Instant.now());
        } catch (RuntimeException ignored) {
            // Review generation must never break interview completion.
        }
    }

    private ReviewResult buildReview(InterviewMapper.InterviewRow row, List<InterviewMapper.TurnRow> turns) {
        String mode = row.getMode() == null ? "综合面试" : row.getMode();
        int score = row.getScore() == null ? 0 : row.getScore();
        if (!ai.available()) return ruleReview(mode, score);
        try {
            String reply = ai.complete(reviewPrompt(row, turns));
            return parseAiReview(reply, mode, score);
        } catch (RuntimeException ignored) {
            return ruleReview(mode, score);
        }
    }

    private String reviewPrompt(InterviewMapper.InterviewRow row, List<InterviewMapper.TurnRow> turns) {
        StringBuilder sb = new StringBuilder();
        sb.append("你是一名资深后端技术面试官。请根据以下模拟面试记录，为学员生成评分与复盘。\n");
        sb.append("面试模式：").append(row.getMode() == null ? "综合面试" : row.getMode()).append("\n");
        sb.append("难度：").append(row.getDifficulty()).append("\n");
        sb.append("综合得分：").append(row.getScore() == null ? 0 : row.getScore()).append("/100\n");
        sb.append("题目与回答：\n");
        for (int index = 0; index < turns.size(); index++) {
            InterviewMapper.TurnRow turn = turns.get(index);
            sb.append(index + 1).append(". 题目：").append(turn.getQuestionSnapshot()).append("\n");
            String answer = turn.getAnswerText();
            if (answer != null && !answer.isBlank()) {
                sb.append("   回答：").append(truncate(answer, 200)).append("\n");
            } else {
                sb.append("   回答：（未作答/超时）\n");
            }
        }
        sb.append("\n请严格只输出一个 JSON 对象，不要输出任何其他文字，格式：");
        sb.append("{\"dimensions\":[{\"dimension\":\"维度名\",\"score\":0到100的整数,\"comment\":\"简短评语\"}],");
        sb.append("\"summary\":\"面向小白的复盘总结文本\"}。");
        sb.append("维度 3 到 5 个，随面试模式动态变化（综合面试偏技术理解/表达清晰/逻辑条理/知识广度）。");
        return sb.toString();
    }

    private ReviewResult parseAiReview(String reply, String mode, int score) {
        try {
            JsonNode root = objectMapper.readTree(extractJson(reply));
            List<Map<String, Object>> dimensions = new ArrayList<>();
            JsonNode dims = root.path("dimensions");
            for (JsonNode dim : dims) {
                if (dimensions.size() >= 6) break;
                String name = dim.path("dimension").asText("");
                if (name.isBlank()) continue;
                int dimScore = clamp(dim.path("score").asInt(score), 0, 100);
                String comment = dim.path("comment").asText("");
                Map<String, Object> entry = new java.util.LinkedHashMap<>();
                entry.put("dimension", name);
                entry.put("score", dimScore);
                entry.put("comment", comment);
                dimensions.add(entry);
            }
            if (dimensions.isEmpty()) return ruleReview(mode, score);
            String summary = root.path("summary").asText("");
            if (summary.isBlank()) summary = ruleSummary(mode, score);
            return new ReviewResult(objectMapper.writeValueAsString(dimensions), summary);
        } catch (Exception ignored) {
            return ruleReview(mode, score);
        }
    }

    /** Rule-based fallback that still varies dimensions by interview mode. */
    private ReviewResult ruleReview(String mode, int score) {
        List<String> dims = switch (mode == null ? "" : mode) {
            case "技术栈专项" -> List.of("技术深度", "实践能力", "架构理解");
            case "简历专项" -> List.of("项目真实性", "技术匹配", "表达能力");
            default -> List.of("技术理解", "表达清晰", "逻辑条理", "知识广度");
        };
        int[] offsets = {0, -5, -10, 5};
        List<Map<String, Object>> dimensions = new ArrayList<>();
        for (int index = 0; index < dims.size(); index++) {
            Map<String, Object> entry = new java.util.LinkedHashMap<>();
            entry.put("dimension", dims.get(index));
            entry.put("score", clamp(score + offsets[index % offsets.length], 0, 100));
            entry.put("comment", "由规则生成：结合得分与面试模式评估，接入 DeepSeek 后自动优化");
            dimensions.add(entry);
        }
        try {
            return new ReviewResult(objectMapper.writeValueAsString(dimensions), ruleSummary(mode, score));
        } catch (com.fasterxml.jackson.core.JsonProcessingException error) {
            return new ReviewResult("[]", ruleSummary(mode, score));
        }
    }

    private String ruleSummary(String mode, int score) {
        String level = score >= 80 ? "表现优秀" : score >= 60 ? "基础扎实" : score >= 40 ? "有待加强" : "需要系统补基础";
        return "（规则生成）本次" + (mode == null ? "综合面试" : mode) + "综合得分 " + score + " 分，" + level
                + "。建议：回答先给结论再展开，用项目案例支撑每个知识点，超时未答的题目整理成文档反复练习。";
    }

    /** Strips markdown fences and trims to the first JSON object in the reply. */
    private String extractJson(String reply) {
        if (reply == null) return "{}";
        String text = reply.trim();
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start < 0 || end <= start) return "{}";
        return text.substring(start, end + 1);
    }

    private String truncate(String value, int max) {
        if (value == null) return "";
        return value.length() <= max ? value : value.substring(0, max) + "…";
    }

    private int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private record ReviewResult(String dimensionsJson, String summary) {}
}
