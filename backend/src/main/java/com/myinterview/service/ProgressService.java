package com.myinterview.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.myinterview.domain.Models;
import com.myinterview.repository.ProgressMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Learning mastery persistence with APP_DEMO_MODE in-memory fallback. */
@Service
public class ProgressService {
    /** Placeholder weak-points text used when no assessment exists yet. */
    private static final String DEFAULT_WEAK_POINTS = "尚未评估";
    /** Scores below this threshold append a weak-points note after an interview. */
    private static final int WEAK_POINTS_SCORE_THRESHOLD = 60;

    private final Map<String, Models.Progress> demoData = new ConcurrentHashMap<>();
    /** Demo-mode mirror of learning_progress.last_practiced_at, keyed by user. */
    private final Map<Long, Instant> demoLastPracticed = new ConcurrentHashMap<>();
    private final ProgressMapper mapper;
    private final ObjectMapper objectMapper;
    private final boolean demoMode;

    public ProgressService(ProgressMapper mapper, ObjectMapper objectMapper,
                           @Value("${app.demo-mode:true}") boolean demoMode) {
        this.mapper = mapper;
        this.objectMapper = objectMapper;
        this.demoMode = demoMode;
    }

    public Models.Progress get(Long userId, String tech) {
        if (demoMode) return demoData.getOrDefault(key(userId, tech), empty(userId, tech));
        var row = mapper.find(userId, tech);
        return row == null ? empty(userId, tech) : toModel(row);
    }

    public Models.Progress update(Long userId, String tech, int delta, String weakPoints) {
        var p = get(userId, tech);
        var next = new Models.Progress(userId, tech,
                Math.max(0, Math.min(100, p.mastery() + delta)),
                p.practiced() + 1, p.streakDays(), weakPoints == null ? p.weakPoints() : weakPoints);
        persist(userId, tech, next, Instant.now());
        return next;
    }

    /**
     * Records one completed interview against every involved technology.
     *
     * <p>Streak days are a per-user, per-day concept: one interview counts as a
     * single practice day even when it touches several technologies. The day
     * decision is therefore computed once from the user's most recent practice
     * timestamp (any record) and applied to every slug, so a multi-technology
     * session never inflates the streak.</p>
     *
     * <ul>
     *   <li>practiced_count: +1 per involved technology.</li>
     *   <li>mastery_score: simple moving average {@code (old + score) / 2} —
     *       repeated sessions pull mastery toward the interview score while
     *       a single bad session can only halve the gap, clamped to [0, 100].</li>
     *   <li>streak_days: unchanged when last practice was today, +1 when it was
     *       yesterday, otherwise reset to 1.</li>
     *   <li>weak_points: when the score is below the threshold, a short note is
     *       appended; otherwise the existing assessment is kept.</li>
     * </ul>
     */
    public void recordInterview(Long userId, List<String> techSlugs, int score, int answeredCount) {
        if (userId == null || techSlugs == null || techSlugs.isEmpty()) return;
        Instant now = Instant.now();
        int streakIncrement = streakIncrement(latestPracticeTime(userId), now);
        for (String tech : techSlugs.stream().distinct().toList()) {
            Models.Progress p = get(userId, tech);
            int nextStreak = switch (streakIncrement) {
                case 0 -> Math.max(1, p.streakDays());     // 今天已练：保持连续
                case 1 -> Math.max(1, p.streakDays() + 1); // 昨天练过：连续 +1
                default -> 1;                               // 首次或中断：重置为 1
            };
            var next = new Models.Progress(userId, tech,
                    Math.min(100, (p.mastery() + score) / 2),
                    p.practiced() + 1, nextStreak, weakPointsNote(p.weakPoints(), score, answeredCount));
            persist(userId, tech, next, now);
        }
    }

    public java.util.List<Models.Progress> list(Long userId) {
        if (demoMode) return demoData.values().stream().filter(p -> p.userId().equals(userId)).toList();
        return mapper.findByUser(userId).stream().map(this::toModel).toList();
    }

    /** 0 = same day, 1 = yesterday, otherwise -1 (first practice or broken streak). */
    private int streakIncrement(Instant lastPracticed, Instant now) {
        if (lastPracticed == null) return -1;
        LocalDate lastDay = lastPracticed.atZone(ZoneId.systemDefault()).toLocalDate();
        LocalDate today = now.atZone(ZoneId.systemDefault()).toLocalDate();
        if (lastDay.equals(today)) return 0;
        if (lastDay.plusDays(1).equals(today)) return 1;
        return -1;
    }

    /** Most recent practice time across all of the user's records. */
    private Instant latestPracticeTime(Long userId) {
        if (demoMode) return demoLastPracticed.get(userId);
        Instant latest = null;
        for (ProgressMapper.ProgressRow row : mapper.findByUser(userId)) {
            Instant at = row.getLastPracticedAt();
            if (at != null && (latest == null || at.isAfter(latest))) latest = at;
        }
        return latest;
    }

    private String weakPointsNote(String existing, int score, int answeredCount) {
        if (score >= WEAK_POINTS_SCORE_THRESHOLD) return existing;
        String note = "本次面试得分 " + score + " 分（作答 " + answeredCount + " 题）";
        if (existing == null || existing.isBlank() || DEFAULT_WEAK_POINTS.equals(existing)) return note;
        return existing + "；" + note;
    }

    private void persist(Long userId, String tech, Models.Progress next, Instant now) {
        if (demoMode) {
            demoData.put(key(userId, tech), next);
            demoLastPracticed.put(userId, now);
            return;
        }
        var row = new ProgressMapper.ProgressRow();
        row.setUserId(userId); row.setTechnology(tech); row.setMastery(next.mastery());
        row.setPracticed(next.practiced()); row.setStreakDays(next.streakDays());
        row.setWeakPoints(encodeWeakPoints(next.weakPoints())); row.setLastPracticedAt(now);
        mapper.upsert(row);
    }

    /** weak_points is a JSON column; store the text as a JSON string. */
    private String encodeWeakPoints(String text) {
        try {
            return objectMapper.writeValueAsString(text == null ? "" : text);
        } catch (JsonProcessingException error) {
            return "\"\"";
        }
    }

    /** Reads the JSON string back; tolerates legacy plain-text values. */
    private String decodeWeakPoints(String json) {
        if (json == null || json.isBlank()) return DEFAULT_WEAK_POINTS;
        try {
            return objectMapper.readValue(json, String.class);
        } catch (Exception ignored) {
            return json; // legacy non-JSON value
        }
    }

    private String key(Long userId, String tech) { return userId + ":" + tech; }
    private Models.Progress empty(Long userId, String tech) { return new Models.Progress(userId, tech, 0, 0, 0, DEFAULT_WEAK_POINTS); }
    private Models.Progress toModel(ProgressMapper.ProgressRow row) {
        return new Models.Progress(row.getUserId(), row.getTechnology(),
                row.getMastery() == null ? 0 : row.getMastery(),
                row.getPracticed() == null ? 0 : row.getPracticed(),
                row.getStreakDays() == null ? 0 : row.getStreakDays(),
                decodeWeakPoints(row.getWeakPoints()));
    }
}
