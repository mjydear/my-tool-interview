package com.myinterview.cache;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.myinterview.domain.Models;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * Small two-level cache for question reads.
 *
 * <p>Caffeine is deliberately usable without any external service. Redis is
 * opt-in and every Redis failure falls back to Caffeine/the database so local
 * demo mode remains usable. List cache keys include a version number; a write
 * increments that number rather than trying to discover every per-user list
 * key in Redis.</p>
 */
@Service
public class QuestionCache {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(QuestionCache.class);
    private static final String PREFIX = "interview:questions:";
    private static final String VERSION_KEY = PREFIX + "version";

    private final Cache<String, Models.Question> localQuestions;
    private final Cache<String, List<Models.Question>> localLists;
    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final boolean caffeineEnabled;
    private final boolean redisEnabled;
    private final Duration ttl;
    private final AtomicLong localVersion = new AtomicLong(1);

    public QuestionCache(StringRedisTemplate redis,
                         ObjectMapper objectMapper,
                         @Value("${app.question-cache.caffeine-enabled:true}") boolean caffeineEnabled,
                         @Value("${app.question-cache.redis-enabled:false}") boolean redisEnabled,
                         @Value("${app.question-cache.ttl-seconds:60}") long ttlSeconds,
                         @Value("${app.question-cache.maximum-size:1000}") long maximumSize) {
        this.redis = redis;
        this.objectMapper = objectMapper;
        this.caffeineEnabled = caffeineEnabled;
        this.redisEnabled = redisEnabled;
        this.ttl = Duration.ofSeconds(Math.max(1, ttlSeconds));
        long size = Math.max(1, maximumSize);
        this.localQuestions = Caffeine.newBuilder().maximumSize(size).expireAfterWrite(ttl).build();
        this.localLists = Caffeine.newBuilder().maximumSize(Math.max(10, size / 4)).expireAfterWrite(ttl).build();
    }

    public List<Models.Question> getList(Long userId, boolean includePublic,
                                          Supplier<List<Models.Question>> loader) {
        String key = listKey(userId, includePublic, cacheVersion());
        if (caffeineEnabled) {
            List<Models.Question> local = localLists.getIfPresent(key);
            if (local != null) return local;
        }

        List<Models.Question> cached = redisList(key);
        if (cached != null) {
            List<Models.Question> immutable = List.copyOf(cached);
            putLocalList(key, immutable);
            return immutable;
        }

        List<Models.Question> loaded = List.copyOf(loader.get());
        putRedis(key, loaded);
        putLocalList(key, loaded);
        return loaded;
    }

    public Models.Question getQuestion(Long id, Supplier<Models.Question> loader) {
        String key = questionKey(id);
        if (caffeineEnabled) {
            Models.Question local = localQuestions.getIfPresent(key);
            if (local != null) return local;
        }

        Models.Question cached = redisQuestion(key);
        if (cached != null) {
            putLocalQuestion(key, cached);
            return cached;
        }

        Models.Question loaded = loader.get();
        if (loaded != null) {
            putRedis(key, loaded);
            putLocalQuestion(key, loaded);
        }
        return loaded;
    }

    /** Invalidate both direct lookups and all local list entries after a write. */
    public void invalidateQuestion(Long id) {
        String questionKey = questionKey(id);
        localQuestions.invalidate(questionKey);
        localLists.invalidateAll();
        localVersion.incrementAndGet();
        if (!redisEnabled) return;
        try {
            redis.delete(questionKey);
            redis.opsForValue().increment(VERSION_KEY);
        } catch (RuntimeException error) {
            // Redis is an optimization. The local version still prevents stale local lists.
            log.debug("redis invalidation failed for question {}", id, error);
        }
    }

    private String cacheVersion() {
        if (!redisEnabled) return String.valueOf(localVersion.get());
        try {
            String current = redis.opsForValue().get(VERSION_KEY);
            if (current != null && !current.isBlank()) return current;
            redis.opsForValue().setIfAbsent(VERSION_KEY, "1");
            String initialized = redis.opsForValue().get(VERSION_KEY);
            return initialized == null ? String.valueOf(localVersion.get()) : initialized;
        } catch (RuntimeException error) {
            log.debug("redis cache version lookup failed, falling back to local version", error);
            return String.valueOf(localVersion.get());
        }
    }

    private List<Models.Question> redisList(String key) {
        if (!redisEnabled) return null;
        try {
            String json = redis.opsForValue().get(key);
            return json == null ? null : objectMapper.readValue(json, new TypeReference<List<Models.Question>>() { });
        } catch (RuntimeException | JsonProcessingException error) {
            log.debug("redis list read failed for key {}", key, error);
            return null;
        }
    }

    private Models.Question redisQuestion(String key) {
        if (!redisEnabled) return null;
        try {
            String json = redis.opsForValue().get(key);
            return json == null ? null : objectMapper.readValue(json, Models.Question.class);
        } catch (RuntimeException | JsonProcessingException error) {
            log.debug("redis question read failed for key {}", key, error);
            return null;
        }
    }

    private void putRedis(String key, Object value) {
        if (!redisEnabled) return;
        try {
            redis.opsForValue().set(key, objectMapper.writeValueAsString(value), ttl);
        } catch (RuntimeException | JsonProcessingException error) {
            // Cache writes must never turn a successful question operation into an outage.
            log.debug("redis write failed for key {}", key, error);
        }
    }

    private void putLocalQuestion(String key, Models.Question question) {
        if (caffeineEnabled) localQuestions.put(key, question);
    }

    private void putLocalList(String key, List<Models.Question> questions) {
        if (caffeineEnabled) localLists.put(key, questions);
    }

    private String questionKey(Long id) {
        return PREFIX + "question:" + id;
    }

    private String listKey(Long userId, boolean includePublic, String version) {
        return PREFIX + "list:v" + version + ":user:" + (userId == null ? "anonymous" : userId)
                + ":public:" + includePublic;
    }
}
