package com.neuronix.chat;

import com.neuronix.chat.dto.Attachments;
import com.neuronix.chat.dto.ConversationResponse;
import com.neuronix.chat.dto.MessageResponse;
import com.neuronix.exception.ConversationNotFoundException;
import com.neuronix.exception.MessageNotFoundException;
import com.neuronix.job.JobPublisher;
import com.neuronix.job.JobType;
import com.neuronix.security.CurrentUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.domain.SliceImpl;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class ConversationService {

    private final ConversationRepository conversationRepository;
    private final CurrentUserService currentUserService;
    private final MessageRepository messageRepository;
    private final AttachmentStore attachments;
    private final RunningTurns runningTurns;
    private final JobPublisher jobs;

    public Slice<ConversationResponse> getMyConversations(String query, int page, int size) {
        return conversationRepository.findByUserAndTitleContainingIgnoreCaseOrderByUpdatedAtDescIdDesc(
                currentUserService.getCurrentUser(), query.trim(), PageRequest.of(page, size)
        ).map(ConversationService::toResponse);
    }

    public Slice<MessageResponse> getConversationMessages(Long conversationId, Long before, int size) {
        Conversation conversation = getOwnedConversation(conversationId);
        Pageable limit = PageRequest.of(0, size);
        Slice<Message> newestFirst = messageRepository.findByConversationAndIdLessThanOrderByIdDesc(
                conversation, before == null ? Long.MAX_VALUE : before, limit);
        List<MessageResponse> oldestFirst = newestFirst.getContent().reversed().stream()
                .map(MessageResponse::of)
                .toList();
        return new SliceImpl<>(oldestFirst, limit, newestFirst.hasNext());
    }

    public MessageResponse getMessageById(Long conversationId, Long messageId) {
        return messageRepository.findByIdAndConversation(messageId, getOwnedConversation(conversationId))
                .map(MessageResponse::of)
                .orElseThrow(() -> new MessageNotFoundException("Message not found"));
    }

    public ConversationResponse renameConversation(Long conversationId, String title) {
        Conversation conversation = getOwnedConversation(conversationId);
        conversation.updateTitle(title.trim());
        return toResponse(conversationRepository.save(conversation));
    }

    @Transactional
    public void deleteConversation(Long conversationId) {
        stop(conversationId);
        conversationRepository.delete(getOwnedConversation(conversationId));
        jobs.publish(JobType.FORGET_CONVERSATION, conversationId);
    }

    @Transactional
    public void deleteAll() {
        conversationRepository.findIdsByUser(currentUserService.getCurrentUser()).forEach(this::deleteConversation);
    }

    public Attachments getAttachments(Long conversationId) {
        return attachments.find(getOwnedConversation(conversationId).getId());
    }

    public void stop(Long conversationId) {
        runningTurns.stop(getOwnedConversation(conversationId).getId());
    }

    /** Someone else's conversation looks exactly like a missing one. */
    Conversation getOwnedConversation(Long conversationId) {
        return conversationRepository.findByIdAndUser(conversationId, currentUserService.getCurrentUser())
                .orElseThrow(() -> new ConversationNotFoundException("Conversation not found"));
    }

    private static ConversationResponse toResponse(Conversation conversation) {
        return new ConversationResponse(conversation.getId(), conversation.getTitle(),
                conversation.getCreatedAt(), conversation.getUpdatedAt());
    }
}
