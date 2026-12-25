package com.neuronix.knowledgebase;

import com.neuronix.document.dto.DocumentResponse;
import com.neuronix.knowledgebase.dto.KnowledgeBaseRequest;
import com.neuronix.knowledgebase.dto.KnowledgeBaseResponse;
import jakarta.validation.Valid;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Lists return a plain array; the X-Has-More header says whether another page exists. */
@RestController
@RequestMapping("/api/v1/knowledge-bases")
@RequiredArgsConstructor
public class KnowledgeBaseController {

    private final KnowledgeBaseService knowledgeBaseService;

    @GetMapping
    public ResponseEntity<List<KnowledgeBaseResponse>> list(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(100) int size
    ) {
        return paged(knowledgeBaseService.list(page, size));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public KnowledgeBaseResponse create(@Valid @RequestBody KnowledgeBaseRequest request) {
        return knowledgeBaseService.create(request);
    }

    @GetMapping("/{id}")
    public KnowledgeBaseResponse get(@PathVariable Long id) {
        return knowledgeBaseService.get(id);
    }

    @PutMapping("/{id}")
    public KnowledgeBaseResponse update(@PathVariable Long id, @Valid @RequestBody KnowledgeBaseRequest request) {
        return knowledgeBaseService.update(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        knowledgeBaseService.delete(id);
    }

    @GetMapping("/{id}/documents")
    public ResponseEntity<List<DocumentResponse>> listDocuments(
            @PathVariable Long id,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "100") @Min(1) @Max(100) int size
    ) {
        return paged(knowledgeBaseService.listDocuments(id, page, size));
    }

    @PutMapping("/{id}/documents/{documentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void addDocument(@PathVariable Long id, @PathVariable Long documentId) {
        knowledgeBaseService.addDocument(id, documentId);
    }

    @DeleteMapping("/{id}/documents/{documentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeDocument(@PathVariable Long id, @PathVariable Long documentId) {
        knowledgeBaseService.removeDocument(id, documentId);
    }

    private static <T> ResponseEntity<List<T>> paged(Slice<T> slice) {
        return ResponseEntity.ok()
                .header("X-Has-More", String.valueOf(slice.hasNext()))
                .body(slice.getContent());
    }
}
