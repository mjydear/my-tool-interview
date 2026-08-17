package com.myinterview.repository;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.Instant;

/**
 * MyBatis persistence for text-PDF resumes.
 *
 * <p>All read and delete statements include {@code user_id}.  This makes the
 * database query itself enforce the same ownership boundary as the service,
 * instead of relying on a later in-memory authorization check.</p>
 */
@Mapper
public interface ResumeMapper {
    @Select("""
        select id, user_id, file_name, extracted_text, oss_object_key, created_at
          from resumes
         where id = #{id} and user_id = #{userId}
        """)
    ResumeRow findOwned(@Param("id") Long id, @Param("userId") Long userId);

    @Insert("""
        insert into resumes
          (user_id, file_name, extracted_text, oss_object_key, parse_status, created_at)
        values
          (#{userId}, #{fileName}, #{extractedText}, #{objectKey}, 'COMPLETED', #{createdAt})
        """)
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insert(ResumeRow row);

    @Delete("delete from resumes where id = #{id} and user_id = #{userId}")
    int deleteOwned(@Param("id") Long id, @Param("userId") Long userId);

    /** Mutable mapping target; ResumeService exposes the immutable API record. */
    class ResumeRow {
        private Long id;
        private Long userId;
        private String fileName;
        private String extractedText;
        private String objectKey;
        private Instant createdAt;

        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }
        public Long getUserId() { return userId; }
        public void setUserId(Long userId) { this.userId = userId; }
        public String getFileName() { return fileName; }
        public void setFileName(String fileName) { this.fileName = fileName; }
        public String getExtractedText() { return extractedText; }
        public void setExtractedText(String extractedText) { this.extractedText = extractedText; }
        public String getObjectKey() { return objectKey; }
        public void setObjectKey(String objectKey) { this.objectKey = objectKey; }
        public Instant getCreatedAt() { return createdAt; }
        public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    }
}
