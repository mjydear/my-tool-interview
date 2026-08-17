package com.myinterview.web;

import com.myinterview.integration.AiInterviewService;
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
    public AiController(AiInterviewService ai) { this.ai = ai; }

    public record StreamRequest(String prompt) {}

    @GetMapping("/status")
    public java.util.Map<String, Object> status() { return java.util.Map.of("available", ai.available(), "mode", ai.available() ? "deepseek" : "demo"); }

    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(Authentication authentication, @RequestBody StreamRequest request) {
        SseEmitter emitter = new SseEmitter(120_000L);
        String prompt = request == null || request.prompt() == null ? "请给出一条面试题的通俗讲解" : request.prompt();
        ai.stream(prompt, chunk -> send(emitter, chunk), () -> complete(emitter), error -> fail(emitter, error));
        return emitter;
    }

    private void send(SseEmitter emitter, String chunk) {
        try { emitter.send(SseEmitter.event().name("message").data(chunk)); } catch (IOException ex) { emitter.completeWithError(ex); }
    }
    private void complete(SseEmitter emitter) { emitter.complete(); }
    private void fail(SseEmitter emitter, Throwable error) { emitter.completeWithError(error); }
}
