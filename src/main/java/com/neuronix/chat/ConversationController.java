package com.neuronix.chat;

import com.neuronix.chat.dto.Attachments;
import com.neuronix.chat.dto.ConversationResponse;
import com.neuronix.chat.dto.MessageResponse;
import com.neuronix.chat.dto.RenameConversationRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Slice;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Lists return a plain array; the X-Has-More header says whether another page exists. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/conversations")
public class ConversationController {

    private static final String HAS_MORE = "X-Has-More";

    private final ConversationService conversationService;

    @GetMapping
    public ResponseEntity<List<ConversationResponse>> getMyConversations(
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "100") @Min(1) @Max(100) int size
    ) {
        return paged(conversationService.getMyConversations(query, page, size));
    }

    /** Newest messages first by page, oldest first within the page. Pass the smallest id seen as "before". */
    @GetMapping("/{conversationId}/messages")
    public ResponseEntity<List<MessageResponse>> getConversationMessages(
            @PathVariable Long conversationId,
            @RequestParam(required = false) Long before,
            @RequestParam(defaultValue = "200") @Min(1) @Max(200) int size
    ) {
        return paged(conversationService.getConversationMessages(conversationId, before, size));
    }

    @GetMapping("/{conversationId}/messages/{messageId}")
    public MessageResponse getMessageById(@PathVariable Long conversationId, @PathVariable Long messageId) {
        return conversationService.getMessageById(conversationId, messageId);
    }

    @PatchMapping("/{conversationId}")
    public ConversationResponse renameConversation(
            @PathVariable Long conversationId,
            @Valid @RequestBody RenameConversationRequest request
    ) {
        return conversationService.renameConversation(conversationId, request.title());
    }

    /** Change them with the next message. */
    @GetMapping("/{conversationId}/attachments")
    public Attachments getAttachments(@PathVariable Long conversationId) {
        return conversationService.getAttachments(conversationId);
    }

    /** Stops the answer that is being written. What there is stays, and the message "continue" goes on with it. */
    @PostMapping("/{conversationId}/stop")
    public ResponseEntity<Void> stop(@PathVariable Long conversationId) {
        conversationService.stop(conversationId);
        return ResponseEntity.noContent().build();
    }

    /** The second path is the old one; it goes away once the frontend no longer uses it. */
    @DeleteMapping({"/{conversationId}", "/{conversationId}/deleteConversation"})
    public ResponseEntity<Void> deleteConversation(@PathVariable Long conversationId) {
        conversationService.deleteConversation(conversationId);
        return ResponseEntity.noContent().build();
    }

    private static <T> ResponseEntity<List<T>> paged(Slice<T> slice) {
        return ResponseEntity.ok().header(HAS_MORE, String.valueOf(slice.hasNext())).body(slice.getContent());
    }
}
