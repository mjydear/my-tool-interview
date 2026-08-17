package com.myinterview.integration;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.function.Consumer;

@Service
@ConditionalOnProperty(prefix = "app.integrations", name = "deepseek-enabled", havingValue = "false", matchIfMissing = true)
public class DemoAiInterviewService implements AiInterviewService {
    @Override public boolean available() { return false; }

    @Override
    public void stream(String prompt, Consumer<String> onChunk, Runnable onComplete, Consumer<Throwable> onError) {
        String text = "Demo mode: DeepSeek is not configured. Explain the concept, a use case, and one project example.";
        for (String chunk : text.split("(?<=\\.)")) onChunk.accept(chunk);
        onComplete.run();
    }
}
