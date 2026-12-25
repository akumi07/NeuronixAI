package com.neuronix.chat;

import com.neuronix.chat.dto.ConversationResponse;
import com.neuronix.chat.dto.MessageResponse;
import com.neuronix.chat.dto.Update_titleConversationRequest;
import com.neuronix.exception.ConversationNotFoundException;
import com.neuronix.security.CurrentUserService;
import com.neuronix.user.User;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import com.neuronix.exception.MessageNotFoundException;

import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ConversationService {

    private final ConversationRepository conversationRepository;
    private final CurrentUserService currentUserService;
    private final MessageRepository messageRepository;

    public List<ConversationResponse> getMyConversations() {

        User user = currentUserService.getCurrentUser();

        List<Conversation> conversations =
                conversationRepository.findByUserOrderByUpdatedAtDesc(user);

        return conversations.stream()
                .map(conversation -> new ConversationResponse(
                        conversation.getId(),
                        conversation.getTitle(),
                        conversation.getCreatedAt(),
                        conversation.getUpdatedAt()
                ))
                .collect(Collectors.toList());
    }
    public List<MessageResponse> getConversationMessages(Long conversationId) {

        User user = currentUserService.getCurrentUser();

        Conversation conversation = conversationRepository
                .findByIdAndUser(conversationId, user)
                .orElseThrow(() ->
                        new ConversationNotFoundException(
                                "Conversation not found"
                        )

                );

        return messageRepository
                .findByConversationOrderByCreatedAtAsc(conversation)
                .stream()
                .map(message -> new MessageResponse(
                        message.getId(),
                        message.getRole(),
                        message.getContent(),
                        message.getCreatedAt()
                ))
                .collect(Collectors.toList());
    }

    //get-message-by-id
    public MessageResponse getMessageById(
            Long conversationId,
            Long messageId
    ) {
        User user = currentUserService.getCurrentUser();

        Conversation conversation = conversationRepository
                .findByIdAndUser(conversationId, user)
                .orElseThrow(() ->
                        new ConversationNotFoundException(
                                "Conversation not found"
                        )
                );

        Message message = messageRepository
                .findByIdAndConversation(messageId, conversation)
                .orElseThrow(() ->
                        new MessageNotFoundException(
                                "Message not found"
                        )
                );

        return new MessageResponse(
                message.getId(),
                message.getRole(),
                message.getContent(),
                message.getCreatedAt()
        );
    }

    public ConversationResponse updateConversationTitle(
            Long conversationId,
            Update_titleConversationRequest request
    ) {



        User user = currentUserService.getCurrentUser();

        Conversation conversation = conversationRepository
                .findByIdAndUser(conversationId, user)
                .orElseThrow(() ->
                        new ConversationNotFoundException(
                                "Conversation not found"
                        )
                );

        conversation.updateTitle(request.getTitle());

        Conversation updatedConversation =
                conversationRepository.save(conversation);

        return new ConversationResponse(
                updatedConversation.getId(),
                updatedConversation.getTitle(),
                updatedConversation.getCreatedAt(),
                updatedConversation.getUpdatedAt()
        );
    }

    //delete conversation
    @Transactional
    public String deleteConversation(Long conversationId) {

        User user = currentUserService.getCurrentUser();

        Conversation conversation = conversationRepository
                .findByIdAndUser(conversationId, user)
                .orElseThrow(() ->
                        new ConversationNotFoundException(
                                "Conversation not found"
                        )
                );

        conversationRepository.delete(conversation);

        return "Deletion successful";
    }
}