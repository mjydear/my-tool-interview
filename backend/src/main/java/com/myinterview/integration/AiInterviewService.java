package com.myinterview.integration;

import java.util.function.Consumer;

/** Streaming AI abstraction. Implementations may call DeepSeek or return deterministic demo text. */
public interface AiInterviewService {
    boolean available();

    /** Streams the model reply in chunks to {@code onChunk}, then calls {@code onComplete} or {@code onError}. */
    void stream(String prompt, Consumer<String> onChunk, Runnable onComplete, Consumer<Throwable> onError);

    /**
     * Synchronous completion: returns the full model reply for the prompt.
     * Implementations must not throw when the backend is unavailable; they
     * return deterministic placeholder text instead.
     */
    String complete(String prompt);
}
