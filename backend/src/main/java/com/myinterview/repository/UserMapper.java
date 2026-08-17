package com.myinterview.repository;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.Instant;

/**
 * MyBatis persistence for application accounts.  Passwords never leave this
 * mapper as plain text: {@code password_hash} contains the BCrypt result
 * created by {@link com.myinterview.service.UserService}.
 */
@Mapper
public interface UserMapper {
    @Select("select id, email, phone, password_hash, role, status, created_at from users where id = #{id}")
    UserRow findById(@Param("id") Long id);

    @Select("select id, email, phone, password_hash, role, status, created_at from users where email = #{email} limit 1")
    UserRow findByEmail(@Param("email") String email);

    @Select("select id, email, phone, password_hash, role, status, created_at from users where phone = #{phone} limit 1")
    UserRow findByPhone(@Param("phone") String phone);

    @Select("""
        select id, email, phone, password_hash, role, status, created_at
          from users
         where email = #{login} or phone = #{login}
         limit 1
        """)
    UserRow findByLogin(@Param("login") String login);

    @Insert("""
        insert into users (email, phone, password_hash, role, status, created_at)
        values (#{email}, #{phone}, #{passwordHash}, #{role}, #{status}, #{createdAt})
        """)
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insert(UserRow row);

    /**
     * Production-only bootstrap upsert. The configured email is the stable
     * identity; restarting with a rotated secret safely replaces the BCrypt
     * hash and restores the administrator role.
     */
    @Insert("""
        insert into users (email, password_hash, role, status, created_at)
        values (#{email}, #{passwordHash}, 'ADMIN', 'ACTIVE', #{createdAt})
        on duplicate key update
            password_hash = #{passwordHash},
            role = 'ADMIN',
            status = 'ACTIVE'
        """)
    int upsertBootstrapAdmin(UserRow row);

    /** Mutable MyBatis mapping target; services convert it to the public record. */
    class UserRow {
        private Long id;
        private String email;
        private String phone;
        private String passwordHash;
        private String role;
        private String status;
        private Instant createdAt;

        public Long getId() { return id; }
        public void setId(Long id) { this.id = id; }
        public String getEmail() { return email; }
        public void setEmail(String email) { this.email = email; }
        public String getPhone() { return phone; }
        public void setPhone(String phone) { this.phone = phone; }
        public String getPasswordHash() { return passwordHash; }
        public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }
        public String getRole() { return role; }
        public void setRole(String role) { this.role = role; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        public Instant getCreatedAt() { return createdAt; }
        public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    }
}
