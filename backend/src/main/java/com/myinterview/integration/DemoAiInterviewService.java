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

    @Override
    public String complete(String prompt) {
        return "Demo mode: DeepSeek is not configured. 面向小白的复盘总结：整体回答覆盖了概念与部分实践，"
                + "建议把每个知识点都接上一个自己项目里的例子，并用「是什么-怎么用-取舍」的结构展开。";
    }
}
