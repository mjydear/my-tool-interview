package com.myinterview.repository;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.Instant;

/**
 * Refresh-token allow-list.  Only a SHA-256 digest of a token is persisted,
 * so a database backup cannot be used as a bearer-token source.
 */
@Mapper
public interface RefreshTokenMapper {
    @Insert("""
        insert into refresh_tokens (user_id, token_hash, remember_me, expires_at, created_at)
        values (#{userId}, #{tokenHash}, #{rememberMe}, #{expiresAt}, #{createdAt})
        """)
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insert(RefreshTokenRow row);

    @Select("""
        select id, user_id, token_hash, remember_me, expires_at, revoked_at, created_at
          from refresh_tokens
         where token_hash = #{tokenHash}
           and revoked_at is null
           and expires_at > #{now}
         limit 1
        """)
    RefreshTokenRow findActive(@Param("tokenHash") String tokenHash, @Param("now") Instant now);

    /**
     * The conditional update makes refresh-token consumption single-use even
     * when two refresh requests race with the same token.
     */
    @Update("""
        update refresh_tokens
           set revoked_at = #{revokedAt}
         where id = #{id}
           and revoked_at is null
           and expires_at > #{now}
        """)
    int revokeActive(@Param("id") Long id, @Param("revokedAt") Instant revokedAt, @Param("now") Instant now);

    @Update("update refresh_tokens set revoked_at = #{revokedAt} where token_hash = #{tokenHash} and revoked_at is null")
    int revoke(@Param("tokenHash") String tokenHash, @Param("revokedAt") Instant revokedAt);

    @Delete("delete from refresh_tokens where expires_at <= #{now}")
    int deleteExpired(@Param("now") Instant now);

    class RefreshTokenRow {
        private Long id;
        private Long userId;
        private String tokenHash;
        private boolean rememberMe;
        private Instant expiresAt;
        private Instant revokedAt;
        private Instant createdAt;

        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }
        public Long getUserId() { return userId; }
        public void setUserId(Long userId) { this.userId = userId; }
        public String getTokenHash() { return tokenHash; }
        public void setTokenHash(String tokenHash) { this.tokenHash = tokenHash; }
        public boolean isRememberMe() { return rememberMe; }
        public void setRememberMe(boolean rememberMe) { this.rememberMe = rememberMe; }
        public Instant getExpiresAt() { return expiresAt; }
        public void setExpiresAt(Instant expiresAt) { this.expiresAt = expiresAt; }
        public Instant getRevokedAt() { return revokedAt; }
        public void setRevokedAt(Instant revokedAt) { this.revokedAt = revokedAt; }
        public Instant getCreatedAt() { return createdAt; }
        public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    }
}
