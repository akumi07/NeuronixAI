package com.neuronix.chat;

import jakarta.persistence.LockModeType;
import com.neuronix.user.User;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.Optional;

public interface ConversationRepository extends JpaRepository<Conversation, Long> {

    Slice<Conversation> findByUserAndTitleContainingIgnoreCaseOrderByUpdatedAtDescIdDesc(
            User user, String title, Pageable pageable);

    Optional<Conversation> findByIdAndUser(Long id, User user);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Conversation> findLockedByIdAndUser(Long id, User user);
}
