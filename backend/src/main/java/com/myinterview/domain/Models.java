package com.myinterview.domain;

import java.time.Instant;
import java.util.List;

public final class Models {
    private Models() {}
    public record User(Long id, String email, String phone, String passwordHash, String role, Instant createdAt) {}
    public record Question(Long id, Long ownerId, String title, String answer, String explanation,
                           String tags, String difficulty, boolean published, String reviewStatus,
                           String reviewComment, Instant createdAt, Instant updatedAt) {}
    public record TechKnowledge(Long id, String slug, String name, String category, String summary,
                                String beginnerContent, String projectUsage, List<String> relatedSlugs,
                                int sortOrder) {}
    public record Interview(Long id, Long userId, String mode, String difficulty, int questionCount,
                            int currentIndex, String status, List<InterviewTurn> turns, Integer score,
                            String scoreDimensions, String summary,
                            Instant createdAt, Instant updatedAt) {}
    public record InterviewTurn(Long id, Long interviewId, Long questionId, String question,
                                String answer, Integer score, String feedback) {}
    public record Progress(Long userId, String technology, int mastery, int practiced, int streakDays, String weakPoints) {}
}
