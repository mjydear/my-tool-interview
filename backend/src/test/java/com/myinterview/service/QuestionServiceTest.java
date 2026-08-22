package com.myinterview.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.myinterview.cache.QuestionCache;
import com.myinterview.domain.Models;
import com.myinterview.integration.EventPublisher;
import com.myinterview.integration.NotificationService;
import com.myinterview.integration.VectorIndexService;
import com.myinterview.repository.QuestionMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.Instant;
import java.util.List;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Pure unit tests for the demo-mode question moderation flow.
 * No Spring context, no MySQL/Redis, no ports.
 */
class QuestionServiceTest {

    private static final Long OWNER_ID = 7L;
    private static final String OWNER_EMAIL = "owner@example.com";

    private QuestionService service;
    private NotificationService notification;
    private UserService userService;

    @BeforeEach
    void setUp() {
        QuestionMapper mapper = mock(QuestionMapper.class);
        EventPublisher events = mock(EventPublisher.class);
        VectorIndexService index = mock(VectorIndexService.class);
        QuestionCache cache = mock(QuestionCache.class);
        OutboxEventService outbox = mock(OutboxEventService.class);
        PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
        notification = mock(NotificationService.class);
        userService = mock(UserService.class);

        service = new QuestionService(mapper, true, events, index, cache, outbox,
                transactionManager, new ObjectMapper(), notification, userService);

        // The question owner has an email on file, so review notifications resolve.
        when(userService.find(OWNER_ID)).thenReturn(
                new Models.User(OWNER_ID, OWNER_EMAIL, null, "hash", "USER", Instant.now()));

        // In demo mode the cache delegates straight to the in-memory store;
        // a plain mock would return null and look like a missing question.
        when(cache.getQuestion(anyLong(), any())).thenAnswer(invocation -> {
            Supplier<Models.Question> loader = invocation.getArgument(1);
            return loader.get();
        });
        when(cache.getList(anyLong(), anyBoolean(), any())).thenAnswer(invocation -> {
            Supplier<List<Models.Question>> loader = invocation.getArgument(2);
            return loader.get();
        });
    }

    @Test
    void createReturnsPrivateDraft() {
        Models.Question created = service.create(OWNER_ID, "What is JVM?", "A runtime.", "Explain it.",
                "java", "INTERMEDIATE");

        assertEquals("DRAFT", created.reviewStatus());
        assertFalse(created.published());
        assertEquals(OWNER_ID, created.ownerId());
    }

    @Test
    void publishMovesDraftToPending() {
        Models.Question created = service.create(OWNER_ID, "What is JVM?", "A runtime.", "Explain it.",
                "java", "INTERMEDIATE");

        Models.Question submitted = service.publish(created.id(), OWNER_ID);

        assertEquals("PENDING", submitted.reviewStatus());
        assertTrue(submitted.published());
    }

    @Test
    void approveMakesQuestionPublic() {
        Models.Question created = service.create(OWNER_ID, "What is JVM?", "A runtime.", "Explain it.",
                "java", "INTERMEDIATE");
        Models.Question submitted = service.publish(created.id(), OWNER_ID);

        Models.Question approved = service.review(submitted.id(), "APPROVED", "looks good");

        assertTrue(approved.published());
        assertEquals("APPROVED", approved.reviewStatus());
    }

    @Test
    void rejectWithoutCommentThrows() {
        Models.Question created = service.create(OWNER_ID, "What is JVM?", "A runtime.", "Explain it.",
                "java", "INTERMEDIATE");
        Models.Question submitted = service.publish(created.id(), OWNER_ID);

        assertThrows(IllegalArgumentException.class,
                () -> service.review(submitted.id(), "REJECTED", null));
    }

    @Test
    void reviewNotifiesOwnerOnApproval() {
        Models.Question created = service.create(OWNER_ID, "What is JVM?", "A runtime.", "Explain it.",
                "java", "INTERMEDIATE");
        Models.Question submitted = service.publish(created.id(), OWNER_ID);

        service.review(submitted.id(), "APPROVED", "well structured");

        // Sent to the author's address, subject and body carry the title, and
        // the admin comment is included in the body.
        verify(notification).sendEmail(eq(OWNER_EMAIL),
                contains("What is JVM?"), contains("well structured"));
    }

    @Test
    void reviewNotifiesOwnerOnRejection() {
        Models.Question created = service.create(OWNER_ID, "What is JVM?", "A runtime.", "Explain it.",
                "java", "INTERMEDIATE");
        Models.Question submitted = service.publish(created.id(), OWNER_ID);

        service.review(submitted.id(), "REJECTED", "please add references");

        verify(notification).sendEmail(eq(OWNER_EMAIL),
                contains("What is JVM?"), contains("please add references"));
    }

    @Test
    void reviewSkipsNotificationWhenOwnerHasNoEmail() {
        // Accounts may register with only a phone; without an email address
        // there is nowhere to send the review result, so no mail is attempted.
        when(userService.find(OWNER_ID)).thenReturn(
                new Models.User(OWNER_ID, null, "13800000000", "hash", "USER", Instant.now()));
        Models.Question created = service.create(OWNER_ID, "What is JVM?", "A runtime.", "Explain it.",
                "java", "INTERMEDIATE");
        Models.Question submitted = service.publish(created.id(), OWNER_ID);

        service.review(submitted.id(), "APPROVED", "ok");

        verify(notification, never()).sendEmail(any(), any(), any());
    }

    @Test
    void importMarkdownSplitsQuestionsByHeading() {
        List<Models.Question> imported = service.importMarkdown(OWNER_ID,
                "## 题1\n内容1\n## 题2\n内容2");

        assertEquals(2, imported.size());
        assertEquals("题1", imported.get(0).title());
        assertEquals("题2", imported.get(1).title());
    }
}
