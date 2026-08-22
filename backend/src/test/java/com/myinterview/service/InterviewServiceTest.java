package com.myinterview.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.myinterview.domain.Models;
import com.myinterview.integration.AiInterviewService;
import com.myinterview.repository.InterviewMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Pure unit tests for the demo-mode interview state machine.
 * No Spring context, no MySQL/Redis, no ports.
 */
class InterviewServiceTest {

    private static final Long USER_ID = 42L;

    private InterviewService service;
    private ProgressService progress;

    @BeforeEach
    void setUp() {
        QuestionService questions = mock(QuestionService.class);
        InterviewMapper mapper = mock(InterviewMapper.class);
        AiInterviewService ai = mock(AiInterviewService.class);
        PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
        progress = mock(ProgressService.class);
        TechKnowledgeService knowledge = mock(TechKnowledgeService.class);

        service = new InterviewService(questions, mapper, ai, new ObjectMapper(),
                transactionManager, progress, knowledge, true);

        // Demo mode only needs a deterministic question pool with >= 3 entries.
        when(questions.list(anyLong(), anyBoolean())).thenReturn(questionPool());
        when(questions.require(anyLong())).thenAnswer(invocation ->
                questionPool().stream()
                        .filter(question -> question.id().equals(invocation.getArgument(0)))
                        .findFirst()
                        .orElse(null));
        when(knowledge.list()).thenReturn(List.of(
                new Models.TechKnowledge(2L, "spring-boot", "Spring Boot", "后端框架",
                        "summary", "content", "usage", List.of(), 30),
                new Models.TechKnowledge(4L, "redis", "Redis", "缓存",
                        "summary", "content", "usage", List.of(), 90),
                new Models.TechKnowledge(5L, "kafka", "Apache Kafka", "消息队列",
                        "summary", "content", "usage", List.of(), 120)));
    }

    private List<Models.Question> questionPool() {
        Instant now = Instant.now();
        return List.of(
                new Models.Question(1L, USER_ID, "What is Spring Boot?", "Auto configuration and starters.",
                        "Explain auto configuration.", "[\"spring\"]", "BEGINNER", true, "APPROVED", null, now, now),
                new Models.Question(2L, USER_ID, "Redis data structures?", "String, Hash, List, Set, ZSet.",
                        "Explain each structure.", "[\"redis\"]", "INTERMEDIATE", true, "APPROVED", null, now, now),
                new Models.Question(3L, USER_ID, "Kafka delivery guarantees?", "Replicas, acks, offsets.",
                        "Explain reliability.", "[\"kafka\"]", "ADVANCED", true, "APPROVED", null, now, now));
    }

    @Test
    void startReturnsFixedTenQuestionsInProgress() {
        Models.Interview interview = service.start(USER_ID, "MIXED", "BEGINNER", 0);

        assertEquals(10, interview.questionCount());
        assertEquals(10, interview.turns().size());
        assertEquals("IN_PROGRESS", interview.status());
        assertEquals(0, interview.currentIndex());
        assertNotNull(interview.createdAt());
    }

    @Test
    void answerAdvancesCurrentIndexAndStoresAnswer() {
        Models.Interview started = service.start(USER_ID, "MIXED", "BEGINNER", 0);

        Models.Interview answered = service.answer(started.id(), USER_ID, 0, "my answer");

        assertEquals("IN_PROGRESS", answered.status());
        assertEquals(1, answered.currentIndex());
        assertNotNull(answered.turns().get(0).answer());
        assertEquals("my answer", answered.turns().get(0).answer());
    }

    @Test
    void finishAfterFiveAnswersCompletesWithScoreFifty() {
        Models.Interview interview = service.start(USER_ID, "MIXED", "BEGINNER", 0);
        for (int index = 0; index < 5; index++) {
            interview = service.answer(interview.id(), USER_ID, index, "answer " + index);
        }

        Models.Interview completed = service.finish(interview.id(), USER_ID);

        assertEquals("COMPLETED", completed.status());
        assertEquals(Integer.valueOf(50), completed.score());
        assertEquals(10, completed.currentIndex());
        assertNotNull(completed.scoreDimensions());
        assertNotNull(completed.summary());

        // Completing an interview updates learning progress for the matched
        // technologies: tags "spring"/"redis"/"kafka" map to the slug set.
        verify(progress).recordInterview(eq(USER_ID), eq(List.of("spring-boot", "redis", "kafka")), eq(50), eq(5));
    }

    @Test
    void abandonMarksInterviewAbandoned() {
        Models.Interview started = service.start(USER_ID, "MIXED", "BEGINNER", 0);

        Models.Interview abandoned = service.abandon(started.id(), USER_ID);

        assertEquals("ABANDONED", abandoned.status());
        assertFalse("IN_PROGRESS".equals(abandoned.status()));
    }

    @Test
    void secondStartReturnsSameInProgressInterview() {
        Models.Interview first = service.start(USER_ID, "MIXED", "BEGINNER", 0);

        Models.Interview second = service.start(USER_ID, "MIXED", "BEGINNER", 0);

        assertEquals(first.id(), second.id());
        assertEquals("IN_PROGRESS", second.status());
        assertEquals(first.currentIndex(), second.currentIndex());
    }

    @Test
    void timedOutTurnAdvancesWithBlankAnswerAndLateSubmitCannotOverwrite() throws Exception {
        Models.Interview started = service.start(USER_ID, "MIXED", "BEGINNER", 0); // BEGINNER deadline = 120s

        // Force the server-side open time into the past so the first turn is already past its deadline.
        java.lang.reflect.Field field = InterviewService.class.getDeclaredField("demoOpenedAt");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        ConcurrentMap<Long, Instant> openedAt = (ConcurrentMap<Long, Instant>) field.get(service);
        openedAt.put(started.id(), Instant.now().minusSeconds(121));

        // A late submit arrives after the deadline: the server settles the turn with a blank
        // answer and advances, never letting the late text overwrite the timeout result.
        Models.Interview afterLate = service.answer(started.id(), USER_ID, 0, "too late");

        assertEquals(1, afterLate.currentIndex());
        assertEquals("", afterLate.turns().get(0).answer());
        assertEquals("IN_PROGRESS", afterLate.status());
    }

    @Test
    void concurrentStartsForSameUserYieldExactlyOneInterview() throws Exception {
        int threads = 8;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        try {
            List<Future<Models.Interview>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(executor.submit(() -> service.start(USER_ID, "MIXED", "BEGINNER", 0)));
            }
            List<Models.Interview> results = new ArrayList<>();
            for (Future<Models.Interview> future : futures) {
                results.add(future.get());
            }
            assertEquals(threads, results.size());
            long distinctIds = results.stream().map(Models.Interview::id).distinct().count();
            assertEquals(1, distinctIds, "all concurrent starts must return the same in-progress interview");
            assertEquals("IN_PROGRESS", results.get(0).status());
        } finally {
            executor.shutdownNow();
        }
    }
}
