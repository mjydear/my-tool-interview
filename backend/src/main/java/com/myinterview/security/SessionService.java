package com.myinterview.security;

import com.myinterview.repository.RefreshTokenMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Refresh-token allow-list and rotation store.
 *
 * <p>Production persists only SHA-256 token digests in MySQL. A refresh
 * consumes (revokes) the old row before a replacement is issued, which gives
 * each refresh token one-time-use semantics. Demo mode deliberately stays
 * fully in-memory so the application can run without infrastructure.</p>
 */
@Service
public class SessionService {
    private final StringRedisTemplate redis;
    private final boolean redisEnabled;
    private final RefreshTokenMapper mapper;
    private final boolean demoMode;
    private final Map<String, String> memory = new ConcurrentHashMap<>();

    public SessionService(StringRedisTemplate redis, RefreshTokenMapper mapper,
                          @Value("${app.session.redis-enabled:false}") boolean redisEnabled,
                          @Value("${app.demo-mode:true}") boolean demoMode) {
        this.redis = redis;
        this.mapper = mapper;
        this.redisEnabled = redisEnabled;
        this.demoMode = demoMode;
    }

    public void save(String refreshToken, Long userId, Duration ttl, boolean remember) {
        String tokenHash = hash(refreshToken);
        if (demoMode) {
            memory.put(tokenHash, String.valueOf(userId));
            return;
        }
        Instant now = Instant.now();
        var row = new RefreshTokenMapper.RefreshTokenRow();
        row.setUserId(userId);
        row.setTokenHash(tokenHash);
        row.setRememberMe(remember);
        row.setExpiresAt(now.plus(safeTtl(ttl)));
        row.setCreatedAt(now);
        mapper.insert(row);
        // Redis is an optional, short-lived accelerator only. MySQL stays
        // canonical, which keeps token rotation valid across restarts.
        if (redisEnabled) redis.opsForValue().set(key(tokenHash), String.valueOf(userId), safeTtl(ttl));
    }

    /** Compatibility overload for internal callers that do not track remember-me. */
    public void save(String refreshToken, Long userId, Duration ttl) {
        save(refreshToken, userId, ttl, false);
    }

    public Long consume(String refreshToken) {
        String tokenHash = hash(refreshToken);
        if (demoMode) {
            String value = memory.remove(tokenHash);
            return value == null ? null : Long.valueOf(value);
        }
        Instant now = Instant.now();
        var row = mapper.findActive(tokenHash, now);
        if (row == null || mapper.revokeActive(row.getId(), now, now) != 1) return null;
        if (redisEnabled) redis.delete(key(tokenHash));
        return row.getUserId();
    }

    public void revoke(String refreshToken) {
        String tokenHash = hash(refreshToken);
        if (demoMode) {
            memory.remove(tokenHash);
            return;
        }
        mapper.revoke(tokenHash, Instant.now());
        if (redisEnabled) redis.delete(key(tokenHash));
    }

    private Duration safeTtl(Duration ttl) {
        return ttl == null || ttl.isNegative() || ttl.isZero() ? Duration.ofSeconds(1) : ttl;
    }

    private String key(String tokenHash) { return "session:refresh:" + tokenHash; }

    private String hash(String token) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            StringBuilder out = new StringBuilder(64);
            for (byte b : hash) out.append(String.format("%02x", b));
            return out.toString();
        } catch (Exception e) { throw new IllegalStateException("cannot hash refresh token", e); }
    }
}
