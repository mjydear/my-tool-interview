package com.myinterview.web;

import com.myinterview.integration.AiInterviewService;
import com.myinterview.integration.UserLlmClientService;
import com.myinterview.service.LlmCredentialService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;

/** Streaming endpoint used by the React client. It remains usable with deterministic demo output. */
@RestController
@RequestMapping("/api/ai")
public class AiController {
    private final AiInterviewService ai;
    private final UserLlmClientService userLlm;
    private final LlmCredentialService credentials;
    private final boolean demoMode;
    public AiController(AiInterviewService ai, UserLlmClientService userLlm, LlmCredentialService credentials,
                        @Value("${app.demo-mode:true}") boolean demoMode) {
        this.ai = ai;
        this.userLlm = userLlm;
        this.credentials = credentials;
        this.demoMode = demoMode;
    }

    public record StreamRequest(String prompt) {}

    @GetMapping("/status")
    public java.util.Map<String, Object> status(Authentication authentication) {
        boolean configured = authentication != null && authentication.getPrincipal() instanceof Long id
                && !credentials.list(id).isEmpty();
        return java.util.Map.of("available", configured || (demoMode && ai.available()),
                "configured", configured, "mode", configured ? "user" : (demoMode ? "demo" : "unconfigured"));
    }

    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(Authentication authentication, @RequestBody StreamRequest request) {
        SseEmitter emitter = new SseEmitter(120_000L);
        String prompt = request == null || request.prompt() == null ? "请给出一条面试题的通俗讲解" : request.prompt();
        if (authentication != null && authentication.getPrincipal() instanceof Long id && !credentials.list(id).isEmpty()) {
            userLlm.stream(id, prompt, chunk -> send(emitter, chunk), () -> complete(emitter), error -> fail(emitter, error));
        } else if (demoMode) {
            ai.stream(prompt, chunk -> send(emitter, chunk), () -> complete(emitter), error -> fail(emitter, error));
        } else {
            fail(emitter, new IllegalStateException("请先配置自己的 LLM Token"));
        }
        return emitter;
    }

    private void send(SseEmitter emitter, String chunk) {
        try { emitter.send(SseEmitter.event().name("message").data(chunk)); } catch (IOException ex) { emitter.completeWithError(ex); }
    }
    private void complete(SseEmitter emitter) { emitter.complete(); }
    private void fail(SseEmitter emitter, Throwable error) { emitter.completeWithError(error); }
}
