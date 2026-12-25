package com.neuronix.document.repository;

import com.neuronix.document.entity.Document;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface DocumentRepository extends JpaRepository<Document, Long> {

    Slice<Document> findByUserIdOrderByCreatedAtDescIdDesc(Long userId, Pageable pageable);

    Optional<Document> findByIdAndUserId(Long id, Long userId);

    Optional<Document> findByUserIdAndContentHash(Long userId, String contentHash);

    List<Document> findByUserIdAndIdIn(Long userId, Collection<Long> ids);

    long countByUserId(Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Document> findLockedById(Long id);
}
