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
    public record Tenant(Long id, String tenantType, String name, Long ownerUserId, String status, String planCode,
                         Instant createdAt, Instant updatedAt) {}
    public record TenantMembership(Long tenantId, Long userId, String roleCode, String status, Instant joinedAt) {}
    public record Workspace(String id, Long tenantId, Long ownerUserId, String name, String companyName,
                            String positionName, String status, String isolationMode, Instant createdAt,
                            Instant updatedAt) {}
    public record WorkspaceMembership(String workspaceId, Long userId, String roleCode, String status,
                                      Instant joinedAt) {}
    public record WorkspaceDatabase(String workspaceId, String databaseName, String databaseHost, int databasePort,
                                    String databaseUsername, String status, String schemaVersion,
                                    String lastError) {}
    public record LlmCredential(Long id, Long userId, String provider, String baseUrl, String modelName,
                                String tokenLast4, String status, Instant lastTestedAt, String lastError,
                                Instant createdAt, Instant updatedAt) {}
}
