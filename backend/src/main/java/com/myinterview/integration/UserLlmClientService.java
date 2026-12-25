package com.myinterview.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.myinterview.service.LlmCredentialService;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;

import java.time.Duration;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/** Executes OpenAI-compatible requests with a credential owned by the caller. */
@Service
public class UserLlmClientService {
    private final WebClient.Builder builder;
    private final ObjectMapper objectMapper;
    private final LlmCredentialService credentials;

    public UserLlmClientService(WebClient.Builder builder, ObjectMapper objectMapper, LlmCredentialService credentials) {
        this.builder = builder;
        this.objectMapper = objectMapper;
        this.credentials = credentials;
    }

    public LlmCredentialService.TestResult test(LlmCredentialService.CredentialConfig config) {
        try {
            String content = complete(config, "请只回复：连接成功");
            if (content == null || content.isBlank()) throw new IllegalStateException("模型返回了空内容");
            return new LlmCredentialService.TestResult(config.provider(), config.modelName(), config.baseUrl(), true, "连接成功");
        } catch (Exception ex) {
            return new LlmCredentialService.TestResult(config.provider(), config.modelName(), config.baseUrl(), false, safeMessage(ex));
        }
    }

    public LlmCredentialService.TestResult test(Long userId, Long credentialId) {
        return test(credentials.requireConfig(userId, credentialId));
    }

    public void stream(Long userId, String prompt, Consumer<String> onChunk, Runnable onComplete, Consumer<Throwable> onError) {
        try {
            LlmCredentialService.CredentialConfig config = credentials.requireConfig(userId, null);
            WebClient client = client(config);
            client.post().uri("/chat/completions").accept(MediaType.TEXT_EVENT_STREAM).contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(Map.of("model", config.modelName(), "stream", true,
                            "messages", new Object[]{Map.of("role", "user", "content", prompt)}))
                    .retrieve().bodyToFlux(new ParameterizedTypeReference<ServerSentEvent<String>>() {})
                    .map(ServerSentEvent::data).filter(Objects::nonNull)
                    .map(this::contentFromEvent).filter(Objects::nonNull).filter(value -> !value.isBlank())
                    .subscribe(onChunk, onError, onComplete);
        } catch (Exception ex) {
            onError.accept(ex);
        }
    }

    public String complete(Long userId, String prompt) {
        return complete(credentials.requireConfig(userId, null), prompt);
    }

    private String complete(LlmCredentialService.CredentialConfig config, String prompt) {
        WebClient client = client(config);
        String payload = client.post().uri("/chat/completions").contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("model", config.modelName(), "stream", false,
                        "messages", new Object[]{Map.of("role", "user", "content", prompt)}))
                .retrieve().bodyToMono(String.class).block(Duration.ofSeconds(45));
        return contentFromResponse(payload);
    }

    private WebClient client(LlmCredentialService.CredentialConfig config) {
        return builder.clone().baseUrl(config.baseUrl()).defaultHeader("Authorization", "Bearer " + config.token()).build();
    }

    private String contentFromEvent(String payload) {
        if ("[DONE]".equals(payload)) return null;
        try {
            JsonNode root = objectMapper.readTree(payload);
            JsonNode delta = root.path("choices").path(0).path("delta").path("content");
            if (delta.isTextual()) return delta.asText();
            JsonNode content = root.path("content");
            return content.isTextual() ? content.asText() : null;
        } catch (Exception ex) {
            throw new IllegalStateException("invalid model stream response");
        }
    }

    private String contentFromResponse(String payload) {
        try {
            JsonNode root = objectMapper.readTree(payload);
            JsonNode content = root.path("choices").path(0).path("message").path("content");
            if (!content.isTextual()) throw new IllegalStateException("model returned no content");
            return content.asText();
        } catch (Exception ex) {
            if (ex instanceof IllegalStateException) throw (IllegalStateException) ex;
            throw new IllegalStateException("invalid model response");
        }
    }

    private String safeMessage(Exception ex) {
        if (ex instanceof WebClientResponseException response) {
            return "模型接口返回 HTTP " + response.getStatusCode().value();
        }
        String message = ex.getMessage();
        return message == null || message.isBlank() ? "模型连接失败" : message.replaceAll("(?i)(bearer\\s+)[^\\s]+", "$1***");
    }
}
