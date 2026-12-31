package com.neuronix.agent;

import com.neuronix.ai.LlmClient;
import com.neuronix.exception.AiUnavailableException;
import com.neuronix.exception.ConflictException;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** One model call without agents. Used while the ai-service is turned off. */
@Component
@ConditionalOnProperty(name = "app.ai-service.enabled", havingValue = "false")
@RequiredArgsConstructor
class SingleModelRunner implements AgentRunner {

    private static final int CHARS_PER_TOKEN = 4;

    private final LlmClient llmClient;

    @Override
    public TurnEvent.Done run(TurnRequest request, Consumer<TurnEvent> listener, TurnControl control) {
        boolean general = request.selectedAgent() == null || request.selectedAgent() == AgentName.GENERAL;
        if (!general || !request.documentIds().isEmpty()) {
            throw new ConflictException("AGENTS_TURNED_OFF", "Agents and documents are not available on this server");
        }
        List<Message> prompt = new ArrayList<>();
        request.history().forEach(past -> prompt.add("user".equals(past.role())
                ? new UserMessage(past.content()) : new AssistantMessage(past.content())));
        prompt.add(new UserMessage(request.message()));

        String answer = llmClient.generateResponse(prompt);
        if (control.isStopped()) {
            throw new TurnStoppedException();
        }
        if (answer == null || answer.isBlank()) {
            throw new AiUnavailableException(new IllegalStateException("The model sent no text"));
        }
        if (request.partialAnswer() != null) {
            listener.accept(new TurnEvent.Resume(0, true)); // it can only answer again
        }
        listener.accept(new TurnEvent.Token(answer));
        long inputChars = prompt.stream().mapToLong(message -> message.getText().length()).sum();
        return TurnEvent.Done.of(answer, AgentName.GENERAL, null, List.of(), "completed",
                new TurnEvent.Usage(inputChars / CHARS_PER_TOKEN, answer.length() / CHARS_PER_TOKEN));
    }

    @Override
    public void forget(long conversationId) {
        // Nothing is remembered.
    }
}
