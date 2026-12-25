package com.neuronix.chat;

import com.neuronix.ai.LlmClient;
import com.neuronix.chat.dto.ChatResponse;
import com.neuronix.security.CurrentUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ChatService {

    /** Older messages are not sent to the model, so the cost of a turn stays bounded. */
    private static final int HISTORY_LIMIT = 20;
    private static final int TITLE_LENGTH = 50;

    private final LlmClient llmClient;
    private final CurrentUserService currentUserService;
    private final ConversationService conversationService;
    private final MessageRepository messageRepository;
    private final ConversationRepository conversationRepository;
    private final TransactionTemplate transactionTemplate;

    /**
     * The model is called outside any transaction, and the turn is saved only once there is an answer.
     * A failed call therefore leaves no unanswered question, and never holds a database connection.
     */
    public ChatResponse chat(Long conversationId, String message) {
        Conversation existing = conversationId == null
                ? null
                : conversationService.getOwnedConversation(conversationId);

        String answer = llmClient.generateResponse(buildPrompt(existing, message));

        return transactionTemplate.execute(status -> {
            Conversation conversation = existing != null
                    ? existing
                    : new Conversation(currentUserService.getCurrentUser(), titleFrom(message));
            conversation.updateTimestamp();
            conversation = conversationRepository.save(conversation);
            messageRepository.save(new Message(conversation, "USER", message));
            messageRepository.save(new Message(conversation, "ASSISTANT", answer));
            return new ChatResponse(conversation.getId(), answer);
        });
    }

    private List<org.springframework.ai.chat.messages.Message> buildPrompt(Conversation conversation, String message) {
        List<org.springframework.ai.chat.messages.Message> prompt = new ArrayList<>();
        if (conversation != null) {
            messageRepository.findByConversationAndIdLessThanOrderByIdDesc(
                            conversation, Long.MAX_VALUE, PageRequest.of(0, HISTORY_LIMIT))
                    .getContent().reversed()
                    .forEach(past -> prompt.add("USER".equals(past.getRole())
                            ? new UserMessage(past.getContent())
                            : new AssistantMessage(past.getContent())));
        }
        prompt.add(new UserMessage(message));
        return prompt;
    }

    private static String titleFrom(String message) {
        String title = message.trim();
        return title.length() > TITLE_LENGTH ? title.substring(0, TITLE_LENGTH).trim() + "..." : title;
    }
}
