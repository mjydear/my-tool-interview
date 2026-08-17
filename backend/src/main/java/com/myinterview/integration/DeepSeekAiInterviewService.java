package com.myinterview.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.myinterview.config.IntegrationProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;

import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

@Service
@ConditionalOnProperty(prefix = "app.integrations", name = "deepseek-enabled", havingValue = "true")
public class DeepSeekAiInterviewService implements AiInterviewService {
    private final WebClient client;
    private final IntegrationProperties properties;
    private final ObjectMapper objectMapper;

    public DeepSeekAiInterviewService(WebClient.Builder builder, IntegrationProperties properties,
                                      ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.client = builder.baseUrl(properties.getDeepseekBaseUrl()).defaultHeader("Authorization", "Bearer " + properties.getDeepseekApiKey()).build();
    }

    @Override public boolean available() { return properties.getDeepseekApiKey() != null && !properties.getDeepseekApiKey().isBlank(); }

    @Override
    public String complete(String prompt) {
        if (!available()) throw new IllegalStateException("DeepSeek API key is not configured");
        return client.post().uri("/chat/completions").contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("model", properties.getDeepseekModel(), "stream", false,
                        "messages", new Object[]{Map.of("role", "user", "content", prompt)}))
                .retrieve().bodyToMono(String.class)
                .map(this::contentFromResponse)
                .block(java.time.Duration.ofSeconds(60));
    }

    @Override public void stream(String prompt, Consumer<String> onChunk, Runnable onComplete, Consumer<Throwable> onError) {
        if (!available()) { onError.accept(new IllegalStateException("DeepSeek API key is not configured")); return; }
        client.post().uri("/chat/completions").accept(MediaType.TEXT_EVENT_STREAM).contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("model", properties.getDeepseekModel(), "stream", true,
                        "messages", new Object[]{Map.of("role", "user", "content", prompt)}))
                .retrieve().bodyToFlux(new ParameterizedTypeReference<ServerSentEvent<String>>() { })
                .map(ServerSentEvent::data)
                .filter(Objects::nonNull)
                .map(this::contentFromEvent)
                .filter(Objects::nonNull)
                .filter(value -> !value.isBlank())
                .subscribe(onChunk, onError, onComplete);
    }

    /** Convert DeepSeek's OpenAI-compatible delta event into displayable text. */
    private String contentFromEvent(String payload) {
        if ("[DONE]".equals(payload)) return null;
        try {
            JsonNode root = objectMapper.readTree(payload);
            JsonNode delta = root.path("choices").path(0).path("delta").path("content");
            if (delta.isTextual()) return delta.asText();
            JsonNode content = root.path("content");
            return content.isTextual() ? content.asText() : null;
        } catch (Exception error) {
            throw new IllegalStateException("invalid DeepSeek stream event", error);
        }
    }

    /** Extract the assistant message text from a non-streaming chat completion response. */
    private String contentFromResponse(String payload) {
        try {
            JsonNode root = objectMapper.readTree(payload);
            JsonNode content = root.path("choices").path(0).path("message").path("content");
            return content.isTextual() ? content.asText() : null;
        } catch (Exception error) {
            throw new IllegalStateException("invalid DeepSeek response", error);
        }
    }
}
