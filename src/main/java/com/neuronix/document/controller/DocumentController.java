package com.neuronix.document.controller;

import com.neuronix.document.dto.DocumentResponse;
import com.neuronix.document.dto.UploadResult;
import com.neuronix.document.service.DocumentService;
import com.neuronix.knowledgebase.KnowledgeBaseService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Slice;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/v1/documents")
@RequiredArgsConstructor
public class DocumentController {

    private final DocumentService documentService;
    private final KnowledgeBaseService knowledgeBaseService;

    /** Stores one PDF and starts processing. Uploading the same file again returns the existing document. */
    @PostMapping
    public DocumentResponse upload(
            @RequestParam("file") MultipartFile file,
            @RequestParam(required = false) Long knowledgeBaseId
    ) {
        checkKnowledgeBase(knowledgeBaseId);
        DocumentResponse document = documentService.upload(file);
        addToKnowledgeBase(knowledgeBaseId, document);
        return document;
    }

    /** Up to 10 files, 50 MB together. A rejected file does not stop the others. */
    @PostMapping("/batch")
    public List<UploadResult> uploadBatch(
            @RequestParam("files") List<MultipartFile> files,
            @RequestParam(required = false) Long knowledgeBaseId
    ) {
        checkKnowledgeBase(knowledgeBaseId);
        List<UploadResult> results = documentService.uploadBatch(files);
        results.forEach(result -> addToKnowledgeBase(knowledgeBaseId, result.document()));
        return results;
    }

    /** Newest first. The X-Has-More header says whether another page exists. */
    @GetMapping
    public ResponseEntity<List<DocumentResponse>> list(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "100") @Min(1) @Max(100) int size
    ) {
        Slice<DocumentResponse> documents = documentService.list(page, size);
        return ResponseEntity.ok()
                .header("X-Has-More", String.valueOf(documents.hasNext()))
                .body(documents.getContent());
    }

    @GetMapping("/{documentId}")
    public DocumentResponse get(@PathVariable Long documentId) {
        return documentService.get(documentId);
    }

    /** Starts processing after it has failed for good, or for a document that has never been processed. */
    @PostMapping("/{documentId}/process")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public DocumentResponse process(@PathVariable Long documentId) {
        return documentService.reprocess(documentId);
    }

    /** Deletes the file, its text and its embeddings. */
    @DeleteMapping("/{documentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long documentId) {
        documentService.delete(documentId);
    }

    /** Before the upload, so that nothing is stored for a knowledge base that does not exist. */
    private void checkKnowledgeBase(Long knowledgeBaseId) {
        if (knowledgeBaseId != null) {
            knowledgeBaseService.assertOwned(knowledgeBaseId);
        }
    }

    private void addToKnowledgeBase(Long knowledgeBaseId, DocumentResponse document) {
        if (knowledgeBaseId != null && document != null) {
            knowledgeBaseService.addDocument(knowledgeBaseId, document.id());
        }
    }
}
