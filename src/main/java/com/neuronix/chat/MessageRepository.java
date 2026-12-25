package com.neuronix.chat;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface MessageRepository extends JpaRepository<Message, Long> {

    Slice<Message> findByConversationAndIdLessThanOrderByIdDesc(
            Conversation conversation, Long beforeId, Pageable pageable);

    Optional<Message> findByIdAndConversation(Long messageId, Conversation conversation);
}
