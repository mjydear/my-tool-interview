package com.myinterview.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class WorkspaceInterviewModels {
    private WorkspaceInterviewModels() {}

    public record StartRequest(Long questionSetId, List<Long> questionIds, Long retryOfInterviewId,
                               String requestId, String difficulty) {}

    public record AnswerRequest(Integer turnIndex, String answer) {}

    public record Interview(Long id, String workspaceId, Long userId, Long questionSetId,
                            Long retryOfInterviewId, String mode, String difficulty, String status,
                            int currentIndex, int questionCount, Instant createdAt, Instant completedAt,
                            BigDecimal score, String summary, String reviewStatus, String reviewError,
                            List<Turn> turns) {}

    public record Turn(Long id, Long questionId, int sequenceNo, String questionSnapshot,
                       String referenceAnswerSnapshot, List<String> followUps, List<Object> sourceCitations,
                       String answer, String feedback, BigDecimal score, Instant openedAt,
                       int answerDeadlineSeconds, Instant answeredAt) {}
}
