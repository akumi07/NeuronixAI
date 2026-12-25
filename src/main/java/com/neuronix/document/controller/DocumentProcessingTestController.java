package com.neuronix.document.controller;

import com.neuronix.exception.BadRequestException;
import com.neuronix.document.entity.Document;
import com.neuronix.document.service.DocumentAccessService;
import com.neuronix.document.service.PdfTextExtractorService;
import com.neuronix.document.service.S3StorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Profile("dev")
@RestController
@RequestMapping("/api/v1/documents/test")
@RequiredArgsConstructor
public class DocumentProcessingTestController {

    private final DocumentAccessService documentAccessService;
    private final S3StorageService s3StorageService;
    private final PdfTextExtractorService pdfTextExtractorService;

    @GetMapping("/{documentId}/extract-text")
    public ResponseEntity<String> extractText(
            @PathVariable Long documentId
    ) {

        Document document = documentAccessService.getOwnedDocument(documentId);

        if (document.getStoragePath() == null) {
            throw new BadRequestException(
                    "Document does not have an S3 storage path"
            );
        }

        byte[] pdfBytes =
                s3StorageService.downloadFile(document.getStoragePath());

        String text = pdfTextExtractorService.extractText(pdfBytes);

        return ResponseEntity.ok(text);
    }
}