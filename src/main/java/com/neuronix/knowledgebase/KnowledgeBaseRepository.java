package com.neuronix.knowledgebase;

import com.neuronix.document.entity.Document;
import com.neuronix.knowledgebase.dto.KnowledgeBaseResponse;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

interface KnowledgeBaseRepository extends JpaRepository<KnowledgeBase, Long> {

    String SUMMARY = """
            select new com.neuronix.knowledgebase.dto.KnowledgeBaseResponse(
                k.id, k.name, k.description, count(d.id),
                count(case when d.status = com.neuronix.document.entity.DocumentStatus.READY then 1 end),
                k.createdAt, k.updatedAt)
            from KnowledgeBase k left join k.documents d
            """;
    String GROUP = " group by k.id, k.name, k.description, k.createdAt, k.updatedAt ";

    Optional<KnowledgeBase> findByIdAndUserId(Long id, Long userId);

    long countByUserId(Long userId);

    @Query(SUMMARY + "where k.user.id = :userId" + GROUP + "order by lower(k.name)")
    Slice<KnowledgeBaseResponse> findSummaries(Long userId, Pageable pageable);

    @Query(SUMMARY + "where k.id = :id and k.user.id = :userId" + GROUP)
    Optional<KnowledgeBaseResponse> findSummary(Long id, Long userId);

    @Query("select d from KnowledgeBase k join k.documents d where k.id = :id order by d.createdAt desc, d.id desc")
    Slice<Document> findDocuments(Long id, Pageable pageable);

    @Transactional
    @Modifying
    @Query(nativeQuery = true, value = """
            INSERT INTO knowledge_base_documents (knowledge_base_id, document_id)
            VALUES (:id, :documentId) ON CONFLICT DO NOTHING
            """)
    void addDocument(Long id, Long documentId);

    @Transactional
    @Modifying
    @Query(nativeQuery = true, value = """
            DELETE FROM knowledge_base_documents WHERE knowledge_base_id = :id AND document_id = :documentId
            """)
    void removeDocument(Long id, Long documentId);
}
