package com.myinterview.service;

import com.myinterview.domain.Models;
import com.myinterview.repository.ProgressMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Learning mastery persistence with APP_DEMO_MODE in-memory fallback. */
@Service
public class ProgressService {
    private final Map<String, Models.Progress> demoData = new ConcurrentHashMap<>();
    private final ProgressMapper mapper;
    private final boolean demoMode;

    public ProgressService(ProgressMapper mapper, @Value("${app.demo-mode:true}") boolean demoMode) {
        this.mapper = mapper;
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
        if (demoMode) {
            demoData.put(key(userId, tech), next);
        } else {
            var row = new ProgressMapper.ProgressRow();
            row.setUserId(userId); row.setTechnology(tech); row.setMastery(next.mastery());
            row.setPracticed(next.practiced()); row.setStreakDays(next.streakDays());
            row.setWeakPoints(next.weakPoints()); row.setLastPracticedAt(Instant.now());
            mapper.upsert(row);
        }
        return next;
    }

    public java.util.List<Models.Progress> list(Long userId) {
        if (demoMode) return demoData.values().stream().filter(p -> p.userId().equals(userId)).toList();
        return mapper.findByUser(userId).stream().map(this::toModel).toList();
    }

    private String key(Long userId, String tech) { return userId + ":" + tech; }
    private Models.Progress empty(Long userId, String tech) { return new Models.Progress(userId, tech, 0, 0, 0, "尚未评估"); }
    private Models.Progress toModel(ProgressMapper.ProgressRow row) {
        return new Models.Progress(row.getUserId(), row.getTechnology(),
                row.getMastery() == null ? 0 : row.getMastery(),
                row.getPracticed() == null ? 0 : row.getPracticed(),
                row.getStreakDays() == null ? 0 : row.getStreakDays(), row.getWeakPoints());
    }
}
