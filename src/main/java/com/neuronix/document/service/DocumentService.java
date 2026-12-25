package com.neuronix.document.service;

import com.neuronix.config.DocumentProperties;
import com.neuronix.document.dto.DocumentResponse;
import com.neuronix.document.dto.UploadResult;
import com.neuronix.document.entity.Document;
import com.neuronix.document.entity.DocumentStatus;
import com.neuronix.document.processing.DocumentQueued;
import com.neuronix.document.repository.DocumentRepository;
import com.neuronix.document.storage.DocumentStorage;
import com.neuronix.exception.ApiException;
import com.neuronix.exception.BadRequestException;
import com.neuronix.exception.ConflictException;
import com.neuronix.exception.DocumentNotFoundException;
import com.neuronix.security.CurrentUserService;
import com.neuronix.user.User;
import com.neuronix.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class DocumentService {

    private static final Logger log = LoggerFactory.getLogger(DocumentService.class);
    private static final int MAX_BATCH_FILES = 10;
    /** After this time, a waiting or running document was most likely interrupted by a restart. */
    private static final Duration STUCK_AFTER = Duration.ofMinutes(10);

    private final DocumentRepository documents;
    private final UserRepository users;
    private final DocumentAccessService documentAccess;
    private final CurrentUserService currentUserService;
    private final DocumentStorage storage;
    private final DocumentProperties properties;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate transaction;

    public DocumentResponse upload(MultipartFile file) {
        UploadedPdf pdf = UploadedPdf.check(file);
        User user = currentUserService.getCurrentUser();
        Optional<Document> existing = findExisting(user, pdf);
        if (existing.isPresent()) {
            return DocumentResponse.of(existing.get());
        }
        checkLimit(user);

        // The name a user chose never becomes part of a storage path.
        String key = "users/%d/documents/%s.pdf".formatted(user.getId(), UUID.randomUUID());
        storage.store(key, file, UploadedPdf.CONTENT_TYPE);
        Document saved;
        try {
            saved = transaction.execute(status -> save(user, pdf, key));
        } catch (RuntimeException exception) {
            deleteQuietly(key);
            throw exception;
        }
        if (!key.equals(saved.getStoragePath())) {
            deleteQuietly(key); // the same file arrived twice at the same time
        }
        return DocumentResponse.of(saved);
    }

    public List<UploadResult> uploadBatch(List<MultipartFile> files) {
        if (files.size() > MAX_BATCH_FILES) {
            throw new BadRequestException("Upload at most " + MAX_BATCH_FILES + " files at a time");
        }
        return files.stream().map(this::uploadOne).toList();
    }

    public Slice<DocumentResponse> list(int page, int size) {
        return documents.findByUserIdOrderByCreatedAtDescIdDesc(
                currentUserService.getCurrentUser().getId(), PageRequest.of(page, size)).map(DocumentResponse::of);
    }

    public DocumentResponse get(Long documentId) {
        return DocumentResponse.of(documentAccess.getOwnedDocument(documentId));
    }

    public DocumentResponse reprocess(Long documentId) {
        documentAccess.assertOwned(documentId);
        return transaction.execute(status -> {
            Document document = documents.findLockedById(documentId)
                    .orElseThrow(() -> new DocumentNotFoundException(documentId));
            if (document.getStatus() == DocumentStatus.READY) {
                throw new ConflictException("DOCUMENT_ALREADY_PROCESSED", "This document is already processed");
            }
            boolean active = document.getStatus() == DocumentStatus.QUEUED
                    || document.getStatus() == DocumentStatus.PROCESSING;
            if (active && document.getStatusChangedAt().plus(STUCK_AFTER).isAfter(Instant.now())) {
                throw new ConflictException("DOCUMENT_BEING_PROCESSED", "This document is being processed");
            }
            document.changeStatus(DocumentStatus.QUEUED);
            events.publishEvent(new DocumentQueued(documentId));
            return DocumentResponse.of(document);
        });
    }

    /** The file goes first: if the storage fails, everything is still there and the user can try again. */
    public void delete(Long documentId) {
        Document document = documentAccess.getOwnedDocument(documentId);
        if (document.getStoragePath() != null) {
            storage.delete(document.getStoragePath());
        }
        documents.deleteById(documentId); // the database removes chunks and embeddings with it
    }

    private UploadResult uploadOne(MultipartFile file) {
        String name = UploadedPdf.cleanName(file.getOriginalFilename());
        try {
            return UploadResult.stored(name, upload(file));
        } catch (ApiException exception) {
            return UploadResult.rejected(name, exception);
        }
    }

    /** Locking the user makes parallel uploads wait for each other, so the limit cannot be exceeded. */
    private Document save(User user, UploadedPdf pdf, String key) {
        users.findLockedById(user.getId());
        Optional<Document> existing = findExisting(user, pdf);
        if (existing.isPresent()) {
            return existing.get();
        }
        checkLimit(user);

        Document document = new Document();
        document.setUser(user);
        document.setFileName(pdf.name());
        document.setFileType(UploadedPdf.CONTENT_TYPE);
        document.setFileSize(pdf.file().getSize());
        document.setContentHash(pdf.contentHash());
        document.setStoragePath(key);
        document.setCreatedAt(LocalDateTime.now());
        document.changeStatus(DocumentStatus.QUEUED);
        Document saved = documents.save(document);
        events.publishEvent(new DocumentQueued(saved.getId()));
        return saved;
    }

    private Optional<Document> findExisting(User user, UploadedPdf pdf) {
        return documents.findByUserIdAndContentHash(user.getId(), pdf.contentHash());
    }

    private void checkLimit(User user) {
        if (documents.countByUserId(user.getId()) >= properties.maxPerUser()) {
            throw new ConflictException("DOCUMENT_LIMIT_REACHED",
                    "You can store up to " + properties.maxPerUser() + " documents. Delete some first");
        }
    }

    private void deleteQuietly(String key) {
        try {
            storage.delete(key);
        } catch (RuntimeException exception) {
            log.warn("Could not remove the unused file {}", key, exception);
        }
    }
}
