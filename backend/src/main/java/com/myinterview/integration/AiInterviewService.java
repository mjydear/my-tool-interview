package com.myinterview.integration;

import java.util.function.Consumer;

/** Streaming AI abstraction. Implementations may call DeepSeek or return deterministic demo text. */
public interface AiInterviewService {
    boolean available();
    void stream(String prompt, Consumer<String> onChunk, Runnable onComplete, Consumer<Throwable> onError);
}
