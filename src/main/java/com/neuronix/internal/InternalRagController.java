package com.neuronix.internal;

import com.neuronix.rag.RetrievalService;
import com.neuronix.rag.RetrievedChunk;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Set;

/** Called by the ai-service only. Keep in sync with docs/contracts/ai-service.yaml. */
@RestController
@RequestMapping("/internal/v1/rag")
@RequiredArgsConstructor
class InternalRagController {

    private static final int DEFAULT_TOP_K = 5;

    private final RetrievalService retrievalService;

    record RetrieveRequest(
            @NotNull Long userId,
            @NotNull @Size(min = 1, max = 100) Set<@NotNull Long> documentIds,
            @NotBlank String query,
            @Min(1) @Max(20) Integer topK
    ) {
    }

    record RetrieveResponse(List<RetrievedChunk> chunks) {
    }

    @PostMapping("/retrieve")
    RetrieveResponse retrieve(@Valid @RequestBody RetrieveRequest request) {
        int topK = request.topK() == null ? DEFAULT_TOP_K : request.topK();
        return new RetrieveResponse(retrievalService.retrieve(
                request.userId(), request.documentIds(), request.query(), topK));
    }
}
