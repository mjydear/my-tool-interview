package com.myinterview.repository;

import com.myinterview.domain.Models;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import java.util.List;

/**
 * MyBatis access for the questions table.  The service deliberately keeps a
 * small in-memory implementation for APP_DEMO_MODE, while production mode
 * uses this mapper and the MySQL schema from infra/schema.sql.
 */
@Mapper
public interface QuestionMapper {
    @Select("""
        select id, owner_id, title, answer, explanation, tags, difficulty,
               published, review_status, review_comment, created_at, updated_at
          from questions
         where (owner_id = #{userId})
            or (#{includePublic} = true and published = true and review_status = 'APPROVED')
         order by updated_at desc, id desc
        """)
    List<QuestionRow> findVisible(@Param("userId") Long userId,
                                  @Param("includePublic") boolean includePublic);

    @Select("select id, owner_id, title, answer, explanation, tags, difficulty, published, review_status, review_comment, created_at, updated_at from questions where id = #{id}")
    QuestionRow findById(@Param("id") Long id);

    /**
     * Ownership is part of the query rather than a follow-up Java check.  It
     * prevents an update or publication request from ever reading another
     * user's private question through the write path.
     */
    @Select("select id, owner_id, title, answer, explanation, tags, difficulty, published, review_status, review_comment, created_at, updated_at from questions where id = #{id} and owner_id = #{ownerId}")
    QuestionRow findOwned(@Param("id") Long id, @Param("ownerId") Long ownerId);

    @Select("""
        select id, owner_id, title, answer, explanation, tags, difficulty,
               published, review_status, review_comment, created_at, updated_at
          from questions
         where published = true and review_status = 'PENDING'
         order by updated_at asc, id asc
        """)
    List<QuestionRow> findPending();

    @Insert("""
        insert into questions
          (owner_id, title, answer, explanation, tags, difficulty, published,
           review_status, review_comment, created_at, updated_at)
        values (#{ownerId}, #{title}, #{answer}, #{explanation}, #{tags},
                #{difficulty}, #{published}, #{reviewStatus}, #{reviewComment},
                #{createdAt}, #{updatedAt})
        """)
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insert(QuestionRow row);

    /** A user can only submit their own non-public draft or rejected question. */
    @Update("""
        update questions
           set published = true, review_status = 'PENDING', review_comment = null,
               updated_at = #{updatedAt}
         where id = #{id}
           and owner_id = #{ownerId}
           and published = false
           and review_status in ('DRAFT', 'REJECTED')
        """)
    int requestPublication(@Param("id") Long id, @Param("ownerId") Long ownerId,
                           @Param("updatedAt") java.time.Instant updatedAt);

    /**
     * Editing an approved public question withdraws it back to a private
     * draft.  The author retains edit rights, while changed content still
     * needs a fresh moderation decision before it is public again.
     */
    @Update("""
        update questions
           set title = #{title}, answer = #{answer}, explanation = #{explanation},
               tags = #{tags}, difficulty = #{difficulty}, published = false,
               review_status = 'DRAFT', review_comment = null,
               updated_at = #{updatedAt}
         where id = #{id} and owner_id = #{ownerId}
        """)
    int updateOwned(QuestionRow row);

    /** Review is a one-way transition from PENDING, guarded against races. */
    @Update("""
        update questions
           set published = #{published}, review_status = #{reviewStatus},
               review_comment = #{reviewComment}, updated_at = #{updatedAt}
         where id = #{id}
           and published = true
           and review_status = 'PENDING'
        """)
    int reviewPending(@Param("id") Long id,
                      @Param("published") boolean published,
                      @Param("reviewStatus") String reviewStatus,
                      @Param("reviewComment") String reviewComment,
                      @Param("updatedAt") java.time.Instant updatedAt);

    @Delete("delete from questions where id = #{id} and owner_id = #{ownerId}")
    int deleteOwned(@Param("id") Long id, @Param("ownerId") Long ownerId);

    /** Mutable mapping target; records are converted by QuestionService. */
    class QuestionRow {
        private Long id;
        private Long ownerId;
        private String title;
        private String answer;
        private String explanation;
        private String tags;
        private String difficulty;
        private boolean published;
        private String reviewStatus;
        private String reviewComment;
        private java.time.Instant createdAt;
        private java.time.Instant updatedAt;

        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }
        public Long getOwnerId() { return ownerId; }
        public void setOwnerId(Long ownerId) { this.ownerId = ownerId; }
        public String getTitle() { return title; }
        public void setTitle(String title) { this.title = title; }
        public String getAnswer() { return answer; }
        public void setAnswer(String answer) { this.answer = answer; }
        public String getExplanation() { return explanation; }
        public void setExplanation(String explanation) { this.explanation = explanation; }
        public String getTags() { return tags; }
        public void setTags(String tags) { this.tags = tags; }
        public String getDifficulty() { return difficulty; }
        public void setDifficulty(String difficulty) { this.difficulty = difficulty; }
        public boolean isPublished() { return published; }
        public void setPublished(boolean published) { this.published = published; }
        public String getReviewStatus() { return reviewStatus; }
        public void setReviewStatus(String reviewStatus) { this.reviewStatus = reviewStatus; }
        public String getReviewComment() { return reviewComment; }
        public void setReviewComment(String reviewComment) { this.reviewComment = reviewComment; }
        public java.time.Instant getCreatedAt() { return createdAt; }
        public void setCreatedAt(java.time.Instant createdAt) { this.createdAt = createdAt; }
        public java.time.Instant getUpdatedAt() { return updatedAt; }
        public void setUpdatedAt(java.time.Instant updatedAt) { this.updatedAt = updatedAt; }
    }
}
