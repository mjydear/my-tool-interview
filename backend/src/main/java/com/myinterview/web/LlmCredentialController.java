package com.myinterview.web;

import com.myinterview.domain.Models;
import com.myinterview.integration.UserLlmClientService;
import com.myinterview.service.LlmCredentialService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/me/llm-credentials")
public class LlmCredentialController {
    private final LlmCredentialService credentials;
    private final UserLlmClientService client;

    public LlmCredentialController(LlmCredentialService credentials, UserLlmClientService client) {
        this.credentials = credentials;
        this.client = client;
    }

    public record SaveRequest(@NotBlank String provider, String baseUrl, @NotBlank String modelName,
                              @NotBlank String token) {}
    public record TestRequest(@NotBlank String provider, String baseUrl, @NotBlank String modelName,
                              @NotBlank String token) {}

    @GetMapping
    public List<Models.LlmCredential> list(Authentication authentication) {
        return credentials.list(userId(authentication));
    }

    @PutMapping
    public Models.LlmCredential save(Authentication authentication, @Valid @RequestBody SaveRequest request) {
        return credentials.upsert(userId(authentication), request.provider(), request.baseUrl(),
                request.modelName(), request.token());
    }

    @PostMapping("/test")
    public ResponseEntity<?> test(@Valid @RequestBody TestRequest request) {
        LlmCredentialService.CredentialConfig config = credentials.unsavedConfig(request.provider(), request.baseUrl(),
                request.modelName(), request.token());
        return ResponseEntity.ok(client.test(config));
    }

    @PostMapping("/{id}/test")
    public ResponseEntity<?> testSaved(Authentication authentication, @PathVariable Long id) {
        LlmCredentialService.TestResult result = client.test(userId(authentication), id);
        credentials.saveTestStatus(userId(authentication), id, result.success(), result.message());
        return ResponseEntity.ok(result);
    }

    @DeleteMapping("/{id}")
    public Map<String, Object> delete(Authentication authentication, @PathVariable Long id) {
        credentials.delete(userId(authentication), id);
        return Map.of("success", true);
    }

    private Long userId(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof Long id)) {
            throw new org.springframework.security.authentication.AuthenticationCredentialsNotFoundException("login required");
        }
        return id;
    }
}
