package com.myinterview.repository;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.Instant;
import java.util.List;

@Mapper
public interface LlmCredentialMapper {
    @Select("""
        select id, user_id, provider, base_url, model_name, token_ciphertext, token_last4, status,
               last_tested_at, last_error, created_at, updated_at
          from llm_credentials where user_id = #{userId} order by provider
        """)
    List<Row> listByUser(@Param("userId") Long userId);

    @Select("""
        select id, user_id, provider, base_url, model_name, token_ciphertext, token_last4, status,
               last_tested_at, last_error, created_at, updated_at
          from llm_credentials where id = #{id} and user_id = #{userId}
        """)
    Row findByIdAndUser(@Param("id") Long id, @Param("userId") Long userId);

    @Select("""
        select id, user_id, provider, base_url, model_name, token_ciphertext, token_last4, status,
               last_tested_at, last_error, created_at, updated_at
          from llm_credentials where user_id = #{userId} and provider = #{provider}
        """)
    Row findByUserProvider(@Param("userId") Long userId, @Param("provider") String provider);

    @Insert("""
        insert into llm_credentials (user_id, provider, base_url, model_name, token_ciphertext, token_last4, status)
        values (#{userId}, #{provider}, #{baseUrl}, #{modelName}, #{tokenCiphertext}, #{tokenLast4}, 'NOT_TESTED')
        on duplicate key update base_url = values(base_url), model_name = values(model_name),
          token_ciphertext = values(token_ciphertext), token_last4 = values(token_last4),
          status = 'NOT_TESTED', last_tested_at = null, last_error = null
        """)
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int upsert(Row row);

    @Update("""
        update llm_credentials set status = #{status}, last_tested_at = #{lastTestedAt}, last_error = #{lastError}
         where id = #{id} and user_id = #{userId}
        """)
    int updateTestStatus(Row row);

    @Delete("delete from llm_credentials where id = #{id} and user_id = #{userId}")
    int delete(@Param("id") Long id, @Param("userId") Long userId);

    class Row {
        private Long id;
        private Long userId;
        private String provider;
        private String baseUrl;
        private String modelName;
        private String tokenCiphertext;
        private String tokenLast4;
        private String status;
        private Instant lastTestedAt;
        private String lastError;
        private Instant createdAt;
        private Instant updatedAt;
        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }
        public Long getUserId() { return userId; }
        public void setUserId(Long userId) { this.userId = userId; }
        public String getProvider() { return provider; }
        public void setProvider(String provider) { this.provider = provider; }
        public String getBaseUrl() { return baseUrl; }
        public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }
        public String getModelName() { return modelName; }
        public void setModelName(String modelName) { this.modelName = modelName; }
        public String getTokenCiphertext() { return tokenCiphertext; }
        public void setTokenCiphertext(String tokenCiphertext) { this.tokenCiphertext = tokenCiphertext; }
        public String getTokenLast4() { return tokenLast4; }
        public void setTokenLast4(String tokenLast4) { this.tokenLast4 = tokenLast4; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        public Instant getLastTestedAt() { return lastTestedAt; }
        public void setLastTestedAt(Instant lastTestedAt) { this.lastTestedAt = lastTestedAt; }
        public String getLastError() { return lastError; }
        public void setLastError(String lastError) { this.lastError = lastError; }
        public Instant getCreatedAt() { return createdAt; }
        public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
        public Instant getUpdatedAt() { return updatedAt; }
        public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
    }
}
