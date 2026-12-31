package com.neuronix.chat;

import com.neuronix.chat.dto.ChatRequest;
import com.neuronix.chat.dto.ChatResponse;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/v1/chat")
@RequiredArgsConstructor
public class ChatController {

    private final ChatService chatService;

    @PostMapping
    public ChatResponse chat(
            @Valid @RequestBody ChatRequest request
    ) {
        return chatService.chat(request);
    }

    /**
     * The same as Server-Sent Events: "start", then "route", "stage", "tool" and "token" while the agents work, and
     * "done" (a ChatResponse) or "error" (an ErrorResponse) at the end.
     */
    @PostMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@Valid @RequestBody ChatRequest request, HttpServletResponse response) {
        response.setHeader("X-Accel-Buffering", "no"); // nginx would hold events back
        return chatService.stream(request);
    }

    /**
     * Goes on with the last answer after it was stopped. No new message is created. The events are the same as above;
     * "resume" says how many characters of the old text stay, because some agents have to repeat their last step.
     */
    @PostMapping(path = "/{conversationId}/continue", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter continueAnswer(@PathVariable Long conversationId, HttpServletResponse response) {
        response.setHeader("X-Accel-Buffering", "no");
        return chatService.continueAnswer(conversationId);
    }
}
