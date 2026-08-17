package com.myinterview.service;

import com.myinterview.domain.Models;
import com.myinterview.repository.UserMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

@Service
public class UserService {
    private final Map<Long, Models.User> users = new ConcurrentHashMap<>();
    private final Map<String, Long> byLogin = new ConcurrentHashMap<>();
    private final AtomicLong ids = new AtomicLong();
    private final PasswordEncoder encoder;
    private final UserMapper mapper;
    private final boolean demoMode;

    public UserService(PasswordEncoder encoder, UserMapper mapper,
                       @Value("${app.demo-mode:true}") boolean demoMode) {
        this.encoder = encoder;
        this.mapper = mapper;
        this.demoMode = demoMode;
        if (demoMode) {
            var admin = new Models.User(ids.incrementAndGet(), "admin@example.com", null,
                    encoder.encode("admin123"), "ADMIN", Instant.now());
            users.put(admin.id(), admin);
            index(admin);
        }
    }

    public Models.User register(String email, String phone, String password) {
        String normalizedEmail = normalizeEmail(email);
        String normalizedPhone = normalizePhone(phone);
        if ((normalizedEmail == null || normalizedEmail.isBlank())
                && (normalizedPhone == null || normalizedPhone.isBlank())) {
            throw new IllegalArgumentException("email or phone is required");
        }
        if (password == null || password.isBlank()) throw new IllegalArgumentException("password is required");
        if (demoMode) {
            if (normalizedEmail != null && byLogin.containsKey(normalizedEmail)
                    || normalizedPhone != null && byLogin.containsKey(normalizedPhone)) {
                throw new IllegalArgumentException("account already exists");
            }
            var user = new Models.User(ids.incrementAndGet(), normalizedEmail, normalizedPhone,
                    encoder.encode(password), "USER", Instant.now());
            users.put(user.id(), user);
            index(user);
            return user;
        }
        if (mapper.findByEmail(normalizedEmail) != null || mapper.findByPhone(normalizedPhone) != null) {
            throw new IllegalArgumentException("account already exists");
        }
        var row = new UserMapper.UserRow();
        row.setEmail(normalizedEmail);
        row.setPhone(normalizedPhone);
        row.setPasswordHash(encoder.encode(password));
        row.setRole("USER");
        row.setStatus("ACTIVE");
        row.setCreatedAt(Instant.now());
        try {
            mapper.insert(row);
        } catch (DuplicateKeyException ex) {
            // Two concurrent registrations can pass the pre-check; let the
            // database unique keys remain the final source of truth.
            throw new IllegalArgumentException("account already exists", ex);
        }
        return toModel(row);
    }

    public Models.User authenticate(String login, String password) {
        String normalized = normalizeLogin(login);
        if (normalized == null || password == null) throw new IllegalArgumentException("invalid credentials");
        if (demoMode) {
            Long id = byLogin.get(normalized);
            Models.User user = id == null ? null : users.get(id);
            if (user == null || !encoder.matches(password, user.passwordHash())) {
                throw new IllegalArgumentException("invalid credentials");
            }
            return user;
        }
        UserMapper.UserRow row = mapper.findByLogin(normalized);
        if (row == null || !"ACTIVE".equalsIgnoreCase(row.getStatus())
                || !encoder.matches(password, row.getPasswordHash())) {
            throw new IllegalArgumentException("invalid credentials");
        }
        return toModel(row);
    }

    public Models.User find(Long id) {
        if (id == null) return null;
        if (demoMode) return users.get(id);
        UserMapper.UserRow row = mapper.findById(id);
        return row == null || !"ACTIVE".equalsIgnoreCase(row.getStatus()) ? null : toModel(row);
    }

    /**
     * Creates or reconfigures the explicitly enabled production bootstrap
     * account. The password is converted to BCrypt before it reaches MyBatis
     * and is never logged or returned by this method.
     */
    @Transactional
    public Models.User bootstrapAdministrator(String email, String password) {
        if (demoMode) {
            throw new IllegalStateException("bootstrap administrator is unavailable in demo mode");
        }
        String normalizedEmail = normalizeEmail(email);
        if (normalizedEmail == null) throw new IllegalArgumentException("bootstrap administrator email is required");
        if (password == null || password.isBlank()) {
            throw new IllegalArgumentException("bootstrap administrator password is required");
        }
        var row = new UserMapper.UserRow();
        row.setEmail(normalizedEmail);
        row.setPasswordHash(encoder.encode(password));
        row.setCreatedAt(Instant.now());
        mapper.upsertBootstrapAdmin(row);
        UserMapper.UserRow persisted = mapper.findByEmail(normalizedEmail);
        if (persisted == null) throw new IllegalStateException("bootstrap administrator could not be persisted");
        return toModel(persisted);
    }

    private void index(Models.User user) {
        users.put(user.id(), user);
        if (user.email() != null && !user.email().isBlank()) byLogin.put(normalizeEmail(user.email()), user.id());
        if (user.phone() != null && !user.phone().isBlank()) byLogin.put(normalizePhone(user.phone()), user.id());
    }

    private Models.User toModel(UserMapper.UserRow row) {
        return new Models.User(row.getId(), row.getEmail(), row.getPhone(), row.getPasswordHash(),
                row.getRole() == null ? "USER" : row.getRole(),
                row.getCreatedAt() == null ? Instant.now() : row.getCreatedAt());
    }

    private String normalizeLogin(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        if (trimmed.isBlank()) return null;
        return trimmed.contains("@") ? trimmed.toLowerCase(java.util.Locale.ROOT) : trimmed;
    }

    private String normalizeEmail(String value) {
        if (value == null || value.isBlank()) return null;
        return value.trim().toLowerCase(java.util.Locale.ROOT);
    }

    private String normalizePhone(String value) {
        if (value == null || value.isBlank()) return null;
        return value.trim();
    }
}
