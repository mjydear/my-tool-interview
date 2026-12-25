package com.myinterview.service;

import com.myinterview.domain.Models;
import com.myinterview.repository.LlmCredentialMapper;
import com.myinterview.security.SecretCryptoService;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class LlmCredentialService {
    private final LlmCredentialMapper mapper;
    private final SecretCryptoService crypto;
    private final Set<String> allowedHosts;

    public LlmCredentialService(LlmCredentialMapper mapper, SecretCryptoService crypto,
                                @Value("${app.llm.allowed-hosts:api.openai.com,api.deepseek.com}") String allowedHosts) {
        this.mapper = mapper;
        this.crypto = crypto;
        this.allowedHosts = Arrays.stream(allowedHosts.split(","))
                .map(host -> host.trim().toLowerCase(Locale.ROOT)).collect(Collectors.toUnmodifiableSet());
    }

    public List<Models.LlmCredential> list(Long userId) {
        return mapper.listByUser(userId).stream().map(this::toModel).toList();
    }

    @Transactional
    public Models.LlmCredential upsert(Long userId, String provider, String baseUrl, String modelName, String token) {
        String normalizedProvider = normalizeProvider(provider);
        String normalizedBaseUrl = normalizeBaseUrl(baseUrl, normalizedProvider);
        String normalizedModel = require(modelName, "model name");
        String normalizedToken = require(token, "token");
        if (normalizedToken.length() < 8) throw new IllegalArgumentException("token is too short");
        LlmCredentialMapper.Row row = new LlmCredentialMapper.Row();
        row.setUserId(userId);
        row.setProvider(normalizedProvider);
        row.setBaseUrl(normalizedBaseUrl);
        row.setModelName(normalizedModel);
        row.setTokenCiphertext(crypto.encrypt(normalizedToken));
        row.setTokenLast4(normalizedToken.substring(Math.max(0, normalizedToken.length() - 4)));
        mapper.upsert(row);
        LlmCredentialMapper.Row persisted = row.getId() == null
                ? mapper.findByUserProvider(userId, normalizedProvider)
                : mapper.findByIdAndUser(row.getId(), userId);
        if (persisted == null) persisted = mapper.findByUserProvider(userId, normalizedProvider);
        return toModel(persisted);
    }

    public Models.LlmCredential require(Long userId, Long id) {
        LlmCredentialMapper.Row row = mapper.findByIdAndUser(id, userId);
        if (row == null) throw new IllegalArgumentException("LLM credential not found");
        return toModel(row);
    }

    public CredentialConfig requireConfig(Long userId, Long id) {
        LlmCredentialMapper.Row row;
        if (id != null) row = mapper.findByIdAndUser(id, userId);
        else row = mapper.listByUser(userId).stream()
                .filter(candidate -> "ACTIVE".equalsIgnoreCase(candidate.getStatus()))
                .findFirst().orElseGet(() -> mapper.listByUser(userId).stream().findFirst().orElse(null));
        if (row == null) throw new IllegalArgumentException("LLM credential is not configured");
        String baseUrl = normalizeBaseUrl(row.getBaseUrl(), row.getProvider());
        return new CredentialConfig(row.getId(), row.getProvider(), baseUrl, row.getModelName(), crypto.decrypt(row.getTokenCiphertext()));
    }

    public CredentialConfig unsavedConfig(String provider, String baseUrl, String modelName, String token) {
        String normalizedProvider = normalizeProvider(provider);
        String normalizedBaseUrl = normalizeBaseUrl(baseUrl, normalizedProvider);
        String normalizedModel = require(modelName, "model name");
        String normalizedToken = require(token, "token");
        if (normalizedToken.length() < 8) throw new IllegalArgumentException("token is too short");
        return new CredentialConfig(null, normalizedProvider, normalizedBaseUrl, normalizedModel, normalizedToken);
    }

    @Transactional
    public TestResult saveTestStatus(Long userId, Long id, boolean success, String error) {
        LlmCredentialMapper.Row row = mapper.findByIdAndUser(id, userId);
        if (row == null) throw new IllegalArgumentException("LLM credential not found");
        row.setStatus(success ? "ACTIVE" : "FAILED");
        row.setLastTestedAt(Instant.now());
        row.setLastError(success ? null : safeError(error));
        mapper.updateTestStatus(row);
        return new TestResult(row.getProvider(), row.getModelName(), row.getBaseUrl(), success, safeError(error));
    }

    @Transactional
    public void delete(Long userId, Long id) {
        if (mapper.delete(id, userId) == 0) throw new IllegalArgumentException("LLM credential not found");
    }

    private Models.LlmCredential toModel(LlmCredentialMapper.Row row) {
        return new Models.LlmCredential(row.getId(), row.getUserId(), row.getProvider(), row.getBaseUrl(),
                row.getModelName(), row.getTokenLast4(), row.getStatus(), row.getLastTestedAt(),
                row.getLastError(), row.getCreatedAt(), row.getUpdatedAt());
    }

    private String normalizeProvider(String provider) {
        String value = require(provider, "provider").toUpperCase(Locale.ROOT);
        if (!value.equals("DEEPSEEK") && !value.equals("OPENAI_COMPATIBLE")) {
            throw new IllegalArgumentException("unsupported LLM provider");
        }
        return value;
    }

    private String normalizeBaseUrl(String baseUrl, String provider) {
        String value = baseUrl == null || baseUrl.isBlank()
                ? (provider.equals("DEEPSEEK") ? "https://api.deepseek.com" : "https://api.openai.com/v1")
                : baseUrl.trim();
        URI uri;
        try {
            uri = URI.create(value);
        } catch (IllegalArgumentException invalid) {
            throw new IllegalArgumentException("模型地址格式无效");
        }
        String host = uri.getHost();
        if (!"https".equalsIgnoreCase(uri.getScheme()) || host == null
                || (uri.getPort() != -1 && uri.getPort() != 443)
                || uri.getUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null
                || !allowedHosts.contains(host.toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("模型地址须使用平台支持的 HTTPS 服务");
        }
        return "https://" + host.toLowerCase(Locale.ROOT) + uri.getRawPath().replaceAll("/+$", "");
    }

    private String require(String value, String name) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException(name + " is required");
        return value.trim();
    }

    private String safeError(String error) {
        if (error == null || error.isBlank()) return null;
        String cleaned = error.replaceAll("(?i)(bearer\\s+)[^\\s]+", "$1***");
        return cleaned.length() > 1000 ? cleaned.substring(0, 1000) : cleaned;
    }

    public record CredentialConfig(Long id, String provider, String baseUrl, String modelName, String token) {}
    public record TestResult(String provider, String modelName, String baseUrl, boolean success, String message) {}
}
