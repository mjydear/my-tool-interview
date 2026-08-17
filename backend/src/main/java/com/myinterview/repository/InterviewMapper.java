package com.myinterview.repository;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.Instant;
import java.util.List;

/** MyBatis persistence for interviews and their question/answer snapshots. */
@Mapper
public interface InterviewMapper {
    /**
     * Serializes every interview state transition for one user.  The service
     * acquires this InnoDB row lock before it looks up or creates an active
     * interview, so two backend instances cannot create two active sessions.
     */
    @Select("select id from users where id = #{userId} for update")
    Long lockUser(@Param("userId") Long userId);

    @Select("select id, user_id, mode, difficulty, question_count, status, current_index, score, score_dimensions, summary, started_at, completed_at, updated_at from interviews where id = #{id}")
    InterviewRow findById(@Param("id") Long id);

    @Select("select id, user_id, mode, difficulty, question_count, status, current_index, score, score_dimensions, summary, started_at, completed_at, updated_at from interviews where user_id = #{userId} order by started_at desc, id desc")
    List<InterviewRow> findByUser(@Param("userId") Long userId);

    @Select("select id, user_id, mode, difficulty, question_count, status, current_index, score, score_dimensions, summary, started_at, completed_at, updated_at from interviews where user_id = #{userId} and status = 'IN_PROGRESS' limit 1")
    InterviewRow findInProgress(@Param("userId") Long userId);

    @Select("select id, user_id, mode, difficulty, question_count, status, current_index, score, score_dimensions, summary, started_at, completed_at, updated_at from interviews where user_id = #{userId} and status = 'IN_PROGRESS' order by started_at desc, id desc limit 1 for update")
    InterviewRow findInProgressForUpdate(@Param("userId") Long userId);

    /** Small scheduler scan; each candidate is re-read under its user's lock. */
    @Select("select id, user_id, mode, difficulty, question_count, status, current_index, score, score_dimensions, summary, started_at, completed_at, updated_at from interviews where status = 'IN_PROGRESS' order by updated_at asc, id asc limit #{limit}")
    List<InterviewRow> findInProgressBatch(@Param("limit") int limit);

    /** Ownership is part of the SQL predicate so an id cannot cross users. */
    @Select("select id, user_id, mode, difficulty, question_count, status, current_index, score, score_dimensions, summary, started_at, completed_at, updated_at from interviews where id = #{id} and user_id = #{userId} for update")
    InterviewRow findOwnedForUpdate(@Param("id") Long id, @Param("userId") Long userId);

    @Insert("insert into interviews (user_id, mode, difficulty, question_count, status, current_index, score, started_at, updated_at) values (#{userId}, #{mode}, #{difficulty}, #{questionCount}, #{status}, #{currentIndex}, #{score}, #{startedAt}, #{updatedAt})")
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insert(InterviewRow row);

    @Select("select id, interview_id, question_id, sequence_no, question_snapshot, reference_answer_snapshot, explanation_snapshot, difficulty, answer_deadline_seconds, opened_at, answer_text, score, feedback, answered_at from interview_questions where interview_id = #{interviewId} order by sequence_no asc")
    List<TurnRow> findTurns(@Param("interviewId") Long interviewId);

    @Insert("insert into interview_questions (interview_id, question_id, sequence_no, question_snapshot, reference_answer_snapshot, explanation_snapshot, difficulty, answer_deadline_seconds, opened_at) values (#{interviewId}, #{questionId}, #{sequenceNo}, #{questionSnapshot}, #{referenceAnswerSnapshot}, #{explanationSnapshot}, #{difficulty}, #{answerDeadlineSeconds}, #{openedAt})")
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insertTurn(TurnRow row);

    /** The unanswered predicate makes a duplicate submit unable to overwrite the first answer. */
    @Update("update interview_questions set answer_text = #{answer}, answered_at = #{answeredAt} where id = #{id} and interview_id = #{interviewId} and answered_at is null")
    int updateTurnAnswer(@Param("id") Long id, @Param("interviewId") Long interviewId,
                         @Param("answer") String answer, @Param("answeredAt") Instant answeredAt);

    /** Opens a question exactly once.  The first turn receives started_at at creation. */
    @Update("update interview_questions set opened_at = #{openedAt} where id = #{id} and interview_id = #{interviewId} and opened_at is null")
    int openTurnIfMissing(@Param("id") Long id, @Param("interviewId") Long interviewId,
                          @Param("openedAt") Instant openedAt);

    @Update("update interviews set current_index = #{nextIndex}, updated_at = #{updatedAt} where id = #{id} and user_id = #{userId} and status = 'IN_PROGRESS' and current_index = #{expectedCurrentIndex}")
    int advance(@Param("id") Long id, @Param("userId") Long userId,
                @Param("expectedCurrentIndex") Integer expectedCurrentIndex,
                @Param("nextIndex") Integer nextIndex, @Param("updatedAt") Instant updatedAt);

    @Update("update interviews set status = 'COMPLETED', score = #{score}, current_index = #{currentIndex}, completed_at = #{completedAt}, updated_at = #{updatedAt} where id = #{id} and user_id = #{userId} and status = 'IN_PROGRESS'")
    int complete(@Param("id") Long id, @Param("userId") Long userId,
                 @Param("score") Integer score, @Param("currentIndex") Integer currentIndex,
                 @Param("completedAt") Instant completedAt, @Param("updatedAt") Instant updatedAt);

    @Update("update interviews set status = 'ABANDONED', completed_at = #{completedAt}, updated_at = #{updatedAt} where id = #{id} and user_id = #{userId} and status = 'IN_PROGRESS'")
    int abandon(@Param("id") Long id, @Param("userId") Long userId,
                @Param("completedAt") Instant completedAt, @Param("updatedAt") Instant updatedAt);

    /** Persists the AI (or rule-based) review produced after an interview completes. */
    @Update("update interviews set score_dimensions = #{scoreDimensions}, summary = #{summary}, updated_at = #{updatedAt} where id = #{id} and user_id = #{userId}")
    int updateReview(@Param("id") Long id, @Param("userId") Long userId,
                     @Param("scoreDimensions") String scoreDimensions,
                     @Param("summary") String summary,
                     @Param("updatedAt") Instant updatedAt);

    class InterviewRow {
        private Long id;
        private Long userId;
        private String mode;
        private String difficulty;
        private Integer questionCount;
        private String status;
        private Integer currentIndex;
        private Integer score;
        private String scoreDimensions;
        private String summary;
        private Instant startedAt;
        private Instant completedAt;
        private Instant updatedAt;

        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }
        public Long getUserId() { return userId; }
        public void setUserId(Long userId) { this.userId = userId; }
        public String getMode() { return mode; }
        public void setMode(String mode) { this.mode = mode; }
        public String getDifficulty() { return difficulty; }
        public void setDifficulty(String difficulty) { this.difficulty = difficulty; }
        public Integer getQuestionCount() { return questionCount; }
        public void setQuestionCount(Integer questionCount) { this.questionCount = questionCount; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        public Integer getCurrentIndex() { return currentIndex; }
        public void setCurrentIndex(Integer currentIndex) { this.currentIndex = currentIndex; }
        public Integer getScore() { return score; }
        public void setScore(Integer score) { this.score = score; }
        public String getScoreDimensions() { return scoreDimensions; }
        public void setScoreDimensions(String scoreDimensions) { this.scoreDimensions = scoreDimensions; }
        public String getSummary() { return summary; }
        public void setSummary(String summary) { this.summary = summary; }
        public Instant getStartedAt() { return startedAt; }
        public void setStartedAt(Instant startedAt) { this.startedAt = startedAt; }
        public Instant getCompletedAt() { return completedAt; }
        public void setCompletedAt(Instant completedAt) { this.completedAt = completedAt; }
        public Instant getUpdatedAt() { return updatedAt; }
        public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
    }

    class TurnRow {
        private Long id;
        private Long interviewId;
        private Long questionId;
        private Integer sequenceNo;
        private String questionSnapshot;
        private String referenceAnswerSnapshot;
        private String explanationSnapshot;
        private String difficulty;
        private Integer answerDeadlineSeconds;
        private Instant openedAt;
        private String answerText;
        private Integer score;
        private String feedback;
        private Instant answeredAt;

        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }
        public Long getInterviewId() { return interviewId; }
        public void setInterviewId(Long interviewId) { this.interviewId = interviewId; }
        public Long getQuestionId() { return questionId; }
        public void setQuestionId(Long questionId) { this.questionId = questionId; }
        public Integer getSequenceNo() { return sequenceNo; }
        public void setSequenceNo(Integer sequenceNo) { this.sequenceNo = sequenceNo; }
        public String getQuestionSnapshot() { return questionSnapshot; }
        public void setQuestionSnapshot(String questionSnapshot) { this.questionSnapshot = questionSnapshot; }
        public String getReferenceAnswerSnapshot() { return referenceAnswerSnapshot; }
        public void setReferenceAnswerSnapshot(String referenceAnswerSnapshot) { this.referenceAnswerSnapshot = referenceAnswerSnapshot; }
        public String getExplanationSnapshot() { return explanationSnapshot; }
        public void setExplanationSnapshot(String explanationSnapshot) { this.explanationSnapshot = explanationSnapshot; }
        public String getDifficulty() { return difficulty; }
        public void setDifficulty(String difficulty) { this.difficulty = difficulty; }
        public Integer getAnswerDeadlineSeconds() { return answerDeadlineSeconds; }
        public void setAnswerDeadlineSeconds(Integer answerDeadlineSeconds) { this.answerDeadlineSeconds = answerDeadlineSeconds; }
        public Instant getOpenedAt() { return openedAt; }
        public void setOpenedAt(Instant openedAt) { this.openedAt = openedAt; }
        public String getAnswerText() { return answerText; }
        public void setAnswerText(String answerText) { this.answerText = answerText; }
        public Integer getScore() { return score; }
        public void setScore(Integer score) { this.score = score; }
        public String getFeedback() { return feedback; }
        public void setFeedback(String feedback) { this.feedback = feedback; }
        public Instant getAnsweredAt() { return answeredAt; }
        public void setAnsweredAt(Instant answeredAt) { this.answeredAt = answeredAt; }
    }
}
