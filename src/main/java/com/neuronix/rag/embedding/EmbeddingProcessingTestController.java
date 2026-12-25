package com.neuronix.rag.embedding;

import com.neuronix.document.service.DocumentAccessService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Profile("dev")
@RestController
@RequestMapping("/api/v1/rag/test")
@RequiredArgsConstructor
public class EmbeddingProcessingTestController {

    private final DocumentEmbeddingService documentEmbeddingService;
    private final DocumentAccessService documentAccessService;

    @PostMapping("/documents/{documentId}/embeddings")
    public ResponseEntity<String> generateEmbeddings(
            @PathVariable Long documentId
    ) {

        documentAccessService.assertOwned(documentId); // 404 if not theirs

        int count =
                documentEmbeddingService.generateEmbeddings(documentId);

        return ResponseEntity.ok(
                "Generated embeddings for " + count + " chunks"
        );
    }
}