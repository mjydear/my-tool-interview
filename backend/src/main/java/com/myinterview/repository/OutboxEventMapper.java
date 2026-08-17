package com.myinterview.repository;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.Instant;
import java.util.List;

/** MyBatis writer for durable domain events consumed by Canal/Kafka relays. */
@Mapper
public interface OutboxEventMapper {
    @Insert("""
        insert into outbox_events (aggregate_type, aggregate_id, event_type, payload, status, retry_count)
        values (#{aggregateType}, #{aggregateId}, #{eventType}, #{payload}, #{status}, #{retryCount})
        """)
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insert(OutboxEventRow row);

    @Select("""
        select id, aggregate_type, aggregate_id, event_type, payload, status, retry_count, published_at, created_at
          from outbox_events
         where status = 'PENDING'
         order by id asc
         limit #{limit}
        """)
    List<OutboxEventRow> findPending(@Param("limit") int limit);

    @Update("""
        update outbox_events
           set status = 'PUBLISHED', published_at = #{publishedAt}
         where id = #{id} and status = 'PENDING'
        """)
    int markPublished(@Param("id") Long id, @Param("publishedAt") Instant publishedAt);

    @Update("update outbox_events set retry_count = retry_count + 1 where id = #{id} and status = 'PENDING'")
    int incrementRetryCount(@Param("id") Long id);

    class OutboxEventRow {
        private Long id;
        private String aggregateType;
        private Long aggregateId;
        private String eventType;
        private String payload;
        private String status;
        private int retryCount;
        private Instant publishedAt;
        private Instant createdAt;

        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }
        public String getAggregateType() { return aggregateType; }
        public void setAggregateType(String aggregateType) { this.aggregateType = aggregateType; }
        public Long getAggregateId() { return aggregateId; }
        public void setAggregateId(Long aggregateId) { this.aggregateId = aggregateId; }
        public String getEventType() { return eventType; }
        public void setEventType(String eventType) { this.eventType = eventType; }
        public String getPayload() { return payload; }
        public void setPayload(String payload) { this.payload = payload; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        public int getRetryCount() { return retryCount; }
        public void setRetryCount(int retryCount) { this.retryCount = retryCount; }
        public Instant getPublishedAt() { return publishedAt; }
        public void setPublishedAt(Instant publishedAt) { this.publishedAt = publishedAt; }
        public Instant getCreatedAt() { return createdAt; }
        public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    }
}
