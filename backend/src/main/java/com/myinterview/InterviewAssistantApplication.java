package com.myinterview;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import com.myinterview.config.IntegrationProperties;
import com.myinterview.config.WorkspaceProperties;

@SpringBootApplication
@EnableConfigurationProperties({IntegrationProperties.class, WorkspaceProperties.class})
public class InterviewAssistantApplication {
    public static void main(String[] args) {
        SpringApplication.run(InterviewAssistantApplication.class, args);
    }
}
