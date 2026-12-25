package com.myinterview.web;

import com.myinterview.security.JwtService;
import com.myinterview.service.UserService;
import com.myinterview.service.TenantService;
import com.myinterview.security.SessionService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final UserService users; private final JwtService jwt; private final SessionService sessions; private final TenantService tenants;
    public AuthController(UserService users, JwtService jwt, SessionService sessions, TenantService tenants) {
        this.users = users; this.jwt = jwt; this.sessions = sessions; this.tenants = tenants;
    }
    public record RegisterRequest(String email, String phone, @NotBlank String password) {}
    public record LoginRequest(@NotBlank String login, @NotBlank String password, boolean remember) {}
    @PostMapping("/register") public ResponseEntity<?> register(@Valid @RequestBody RegisterRequest r) {
        var u = users.register(r.email(), r.phone(), r.password());
        tenants.ensurePersonalTenant(u.id(), loginFor(u));
        return ResponseEntity.ok(tokens(u.id(), loginFor(u), u.role(), false));
    }
    @PostMapping("/login") public ResponseEntity<?> login(@Valid @RequestBody LoginRequest r) {
        var u = users.authenticate(r.login(), r.password());
        tenants.ensurePersonalTenant(u.id(), loginFor(u));
        return ResponseEntity.ok(tokens(u.id(), loginFor(u), u.role(), r.remember()));
    }
    @GetMapping("/me")
    public ResponseEntity<?> me(org.springframework.security.core.Authentication authentication) {
        Long userId = (Long) authentication.getPrincipal();
        var user = users.find(userId);
        if (user == null) throw new IllegalArgumentException("user not found");
        return ResponseEntity.ok(java.util.Map.of(
                "userId", user.id(), "login", loginFor(user), "role", user.role(),
                "tenants", tenants.listForUser(userId)));
    }
    public record RefreshRequest(@NotBlank String refreshToken) {}
    @PostMapping("/refresh") @Transactional public ResponseEntity<?> refresh(@Valid @RequestBody RefreshRequest r) {
        try {
            var claims = jwt.parse(r.refreshToken());
            if (!"refresh".equals(jwt.type(r.refreshToken()))) throw new IllegalArgumentException("invalid refresh token type");
            Long uid = sessions.consume(r.refreshToken());
            if (uid == null || !uid.equals(Long.valueOf(claims.getSubject()))) throw new IllegalArgumentException("refresh token is revoked or expired");
            var u = users.find(uid); if (u == null) throw new IllegalArgumentException("user not found");
            return ResponseEntity.ok(tokens(u.id(), loginFor(u), u.role(), jwt.remember(r.refreshToken())));
        } catch (io.jsonwebtoken.JwtException | IllegalArgumentException e) {
            throw new IllegalArgumentException("invalid refresh token");
        }
    }
    @PostMapping("/logout") public ResponseEntity<?> logout(@Valid @RequestBody RefreshRequest r) { sessions.revoke(r.refreshToken()); return ResponseEntity.ok(java.util.Map.of("success", true)); }
    private TokenResponse tokens(Long id, String login, String role, boolean remember) {
        String access = jwt.issueAccess(id, login, role);
        String refresh = jwt.issueRefresh(id, login, role, remember);
        var expiration = jwt.parse(refresh).getExpiration().toInstant();
        sessions.save(refresh, id, java.time.Duration.between(java.time.Instant.now(), expiration), remember);
        return new TokenResponse(access, refresh, id, role, login);
    }
    private String loginFor(com.myinterview.domain.Models.User user) {
        return user.email() == null || user.email().isBlank() ? user.phone() : user.email();
    }
    public record TokenResponse(String accessToken, String refreshToken, Long userId, String role, String login) {}
}
