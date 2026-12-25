package com.neuronix.knowledgebase;

import com.neuronix.document.dto.DocumentResponse;
import com.neuronix.document.service.DocumentAccessService;
import com.neuronix.exception.ConflictException;
import com.neuronix.exception.DocumentNotFoundException;
import com.neuronix.exception.KnowledgeBaseNotFoundException;
import com.neuronix.knowledgebase.dto.KnowledgeBaseRequest;
import com.neuronix.knowledgebase.dto.KnowledgeBaseResponse;
import com.neuronix.security.CurrentUserService;
import com.neuronix.user.User;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class KnowledgeBaseService {

    private static final int MAX_PER_USER = 50;

    private final KnowledgeBaseRepository knowledgeBases;
    private final DocumentAccessService documentAccess;
    private final CurrentUserService currentUserService;

    public Slice<KnowledgeBaseResponse> list(int page, int size) {
        return knowledgeBases.findSummaries(currentUserId(), PageRequest.of(page, size));
    }

    public KnowledgeBaseResponse get(Long id) {
        return knowledgeBases.findSummary(id, currentUserId())
                .orElseThrow(() -> new KnowledgeBaseNotFoundException(id));
    }

    public KnowledgeBaseResponse create(KnowledgeBaseRequest request) {
        User user = currentUserService.getCurrentUser();
        if (knowledgeBases.countByUserId(user.getId()) >= MAX_PER_USER) {
            throw new ConflictException("KNOWLEDGE_BASE_LIMIT_REACHED",
                    "You can have up to " + MAX_PER_USER + " knowledge bases");
        }
        return save(new KnowledgeBase(user, request.name(), request.description()));
    }

    public KnowledgeBaseResponse update(Long id, KnowledgeBaseRequest request) {
        KnowledgeBase knowledgeBase = getOwned(id);
        knowledgeBase.update(request.name(), request.description());
        return save(knowledgeBase);
    }

    /** The documents themselves stay. */
    public void delete(Long id) {
        knowledgeBases.deleteById(getOwned(id).getId());
    }

    public Slice<DocumentResponse> listDocuments(Long id, int page, int size) {
        return knowledgeBases.findDocuments(getOwned(id).getId(), PageRequest.of(page, size))
                .map(DocumentResponse::of);
    }

    /** Does nothing if the document is already in the knowledge base. */
    public void addDocument(Long id, Long documentId) {
        assertOwned(id);
        documentAccess.assertOwned(documentId);
        try {
            knowledgeBases.addDocument(id, documentId);
        } catch (DataIntegrityViolationException exception) {
            throw new DocumentNotFoundException(documentId); // deleted a moment ago
        }
    }

    public void removeDocument(Long id, Long documentId) {
        assertOwned(id);
        documentAccess.assertOwned(documentId);
        knowledgeBases.removeDocument(id, documentId);
    }

    public void assertOwned(Long id) {
        getOwned(id);
    }

    /** Someone else's knowledge base looks exactly like a missing one. */
    private KnowledgeBase getOwned(Long id) {
        return knowledgeBases.findByIdAndUserId(id, currentUserId())
                .orElseThrow(() -> new KnowledgeBaseNotFoundException(id));
    }

    private KnowledgeBaseResponse save(KnowledgeBase knowledgeBase) {
        try {
            return get(knowledgeBases.saveAndFlush(knowledgeBase).getId());
        } catch (DataIntegrityViolationException exception) {
            throw new ConflictException("KNOWLEDGE_BASE_NAME_TAKEN", "You already have a knowledge base with this name");
        }
    }

    private Long currentUserId() {
        return currentUserService.getCurrentUser().getId();
    }
}
