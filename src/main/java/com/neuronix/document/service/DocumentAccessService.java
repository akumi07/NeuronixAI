package com.neuronix.document.service;

import com.neuronix.document.entity.Document;
import com.neuronix.document.repository.DocumentRepository;
import com.neuronix.exception.DocumentNotFoundException;
import com.neuronix.security.CurrentUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class DocumentAccessService {

    private final DocumentRepository documentRepository;
    private final CurrentUserService currentUserService;

    /**
     * Returns the document only if it belongs to the current user.
     * Otherwise throws DocumentNotFoundException (404), so we never
     * reveal that someone else's document exists.
     */
    public Document getOwnedDocument(Long documentId) {
        Long userId = currentUserService.getCurrentUser().getId();

        return documentRepository.findByIdAndUserId(documentId, userId)
                .orElseThrow(() -> new DocumentNotFoundException(documentId));
    }

    /**
     * Only checks ownership. Throws DocumentNotFoundException (404)
     * if the document doesn't exist or belongs to someone else.
     */
    public void assertOwned(Long documentId) {
        getOwnedDocument(documentId);
    }
}