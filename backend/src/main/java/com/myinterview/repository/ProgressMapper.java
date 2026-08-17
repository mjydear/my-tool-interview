package com.myinterview.repository;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.Instant;
import java.util.List;

/** MyBatis persistence for the per-user technology mastery score. */
@Mapper
public interface ProgressMapper {
    @Select("select user_id, technology_slug, mastery_score, practiced_count, streak_days, weak_points from learning_progress where user_id = #{userId} and technology_slug = #{technology}")
    ProgressRow find(@Param("userId") Long userId, @Param("technology") String technology);

    @Select("select user_id, technology_slug, mastery_score, practiced_count, streak_days, weak_points from learning_progress where user_id = #{userId} order by technology_slug")
    List<ProgressRow> findByUser(@Param("userId") Long userId);

    @Insert("insert into learning_progress (user_id, technology_slug, mastery_score, practiced_count, streak_days, weak_points, last_practiced_at) values (#{userId}, #{technology}, #{mastery}, #{practiced}, #{streakDays}, #{weakPoints}, #{lastPracticedAt}) on duplicate key update mastery_score = values(mastery_score), practiced_count = values(practiced_count), streak_days = values(streak_days), weak_points = values(weak_points), last_practiced_at = values(last_practiced_at), updated_at = current_timestamp(3)")
    int upsert(ProgressRow row);

    class ProgressRow {
        private Long userId;
        private String technology;
        private Integer mastery;
        private Integer practiced;
        private Integer streakDays;
        private String weakPoints;
        private Instant lastPracticedAt;

        public Long getUserId() { return userId; }
        public void setUserId(Long userId) { this.userId = userId; }
        public String getTechnology() { return technology; }
        public void setTechnology(String technology) { this.technology = technology; }
        public Integer getMastery() { return mastery; }
        public void setMastery(Integer mastery) { this.mastery = mastery; }
        public Integer getPracticed() { return practiced; }
        public void setPracticed(Integer practiced) { this.practiced = practiced; }
        public Integer getStreakDays() { return streakDays; }
        public void setStreakDays(Integer streakDays) { this.streakDays = streakDays; }
        public String getWeakPoints() { return weakPoints; }
        public void setWeakPoints(String weakPoints) { this.weakPoints = weakPoints; }
        public Instant getLastPracticedAt() { return lastPracticedAt; }
        public void setLastPracticedAt(Instant lastPracticedAt) { this.lastPracticedAt = lastPracticedAt; }
    }
}
