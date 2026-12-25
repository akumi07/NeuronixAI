package com.neuronix.ai;

import com.neuronix.exception.AiUnavailableException;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.Message;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class OpenAiLlmClient implements LlmClient {

    private final ChatClient chatClient;

    public OpenAiLlmClient(ChatClient.Builder builder) {
        this.chatClient = builder.build();
    }

    @Override
    public String generateResponse(List<Message> messages) {

        try {
            return chatClient
                    .prompt()
                    .messages(messages)
                    .call()
                    .content();
        } catch (RuntimeException exception) {
            throw new AiUnavailableException(exception);
        }
    }
}