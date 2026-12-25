package com.neuronix.chat;

import com.neuronix.chat.dto.Attachments;
import com.neuronix.exception.ConflictException;
import com.neuronix.exception.DocumentNotFoundException;
import com.neuronix.exception.KnowledgeBaseNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.LongFunction;

@Repository
@RequiredArgsConstructor
class AttachmentStore {

    private static final int MAX_DOCUMENTS = 100;

    private final NamedParameterJdbcTemplate jdbc;

    /** Someone else's document or knowledge base looks exactly like a missing one. */
    void replace(Long conversationId, Long userId, Attachments attachments) {
        requireOwned("documents", userId, attachments.documentIds(), DocumentNotFoundException::new);
        requireOwned("knowledge_bases", userId, attachments.knowledgeBaseIds(), KnowledgeBaseNotFoundException::new);
        jdbc.update("DELETE FROM conversation_documents WHERE conversation_id = :id", Map.of("id", conversationId));
        jdbc.update("DELETE FROM conversation_knowledge_bases WHERE conversation_id = :id",
                Map.of("id", conversationId));
        attachments.documentIds().forEach(document -> jdbc.update(
                "INSERT INTO conversation_documents VALUES (:id, :document)",
                Map.of("id", conversationId, "document", document)));
        attachments.knowledgeBaseIds().forEach(base -> jdbc.update(
                "INSERT INTO conversation_knowledge_bases VALUES (:id, :base)",
                Map.of("id", conversationId, "base", base)));
    }

    /** @param table one of our own constants, never user input */
    private void requireOwned(String table, Long userId, Set<Long> ids, LongFunction<RuntimeException> notFound) {
        if (ids.isEmpty()) {
            return;
        }
        Set<Long> owned = new HashSet<>(jdbc.queryForList(
                "SELECT id FROM " + table + " WHERE user_id = :userId AND id IN (:ids)",
                Map.of("userId", userId, "ids", ids), Long.class));
        ids.stream().filter(id -> !owned.contains(id)).findFirst().ifPresent(id -> {
            throw notFound.apply(id);
        });
    }

    Attachments find(Long conversationId) {
        Map<String, Long> id = Map.of("id", conversationId);
        return new Attachments(
                new HashSet<>(jdbc.queryForList("SELECT knowledge_base_id FROM conversation_knowledge_bases "
                        + "WHERE conversation_id = :id", id, Long.class)),
                new HashSet<>(jdbc.queryForList("SELECT document_id FROM conversation_documents "
                        + "WHERE conversation_id = :id", id, Long.class)));
    }

    /** The attached documents, also those in attached knowledge bases, that can be searched now. */
    List<Long> readyDocuments(Long conversationId, Long userId) {
        if (find(conversationId).isEmpty()) {
            return List.of();
        }
        List<Long> ready = jdbc.queryForList("""
                SELECT d.id FROM documents d
                WHERE d.user_id = :userId AND d.status = 'READY' AND d.id IN (
                    SELECT document_id FROM conversation_documents WHERE conversation_id = :id
                    UNION
                    SELECT kd.document_id FROM knowledge_base_documents kd
                    JOIN conversation_knowledge_bases ck ON ck.knowledge_base_id = kd.knowledge_base_id
                    WHERE ck.conversation_id = :id)
                ORDER BY d.id DESC LIMIT :max
                """, Map.of("userId", userId, "id", conversationId, "max", MAX_DOCUMENTS), Long.class);
        if (ready.isEmpty()) {
            throw new ConflictException("DOCUMENTS_NOT_READY", "None of the attached documents is ready yet");
        }
        return ready;
    }
}
