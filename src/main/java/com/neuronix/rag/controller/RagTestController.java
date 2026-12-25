package com.neuronix.rag.controller;

import com.neuronix.document.service.DocumentAccessService;
import com.neuronix.rag.service.RagService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Profile("dev")
@RestController
@RequestMapping("/api/v1/rag/test")
@RequiredArgsConstructor
public class RagTestController {

    private final RagService ragService;
    private final DocumentAccessService documentAccessService;

    @GetMapping("/documents/{documentId}/ask")
    public ResponseEntity<String> askQuestion(
            @PathVariable Long documentId,
            @RequestParam String question,
            @RequestParam(defaultValue = "5") int topK
    ) {

        documentAccessService.assertOwned(documentId); // 404 if not theirs

        String answer =
                ragService.answerQuestion(documentId, question, topK);

        return ResponseEntity.ok(answer);
    }
}