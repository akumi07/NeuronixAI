package com.neuronix.document;

import com.neuronix.document.entity.Document;
import com.neuronix.document.repository.DocumentRepository;
import com.neuronix.support.IntegrationTest;
import com.neuronix.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;

import java.time.LocalDateTime;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DocumentOwnershipTest extends IntegrationTest {

    @Autowired
    private DocumentRepository documents;
    @Autowired
    private UserRepository users;

    private String owner;
    private String intruder;
    private Long documentId;

    @BeforeEach
    void createDocument() throws Exception {
        String email = uniqueEmail();
        owner = registerAndGetBearer(email);
        intruder = registerAndGetBearer(uniqueEmail());

        Document document = new Document();
        document.setUser(users.findByEmail(email).orElseThrow());
        document.setFileName("notes.pdf");
        document.setFileType("application/pdf");
        document.setStatus("UPLOADED");
        document.setCreatedAt(LocalDateTime.now());
        document.setUpdatedAt(LocalDateTime.now());
        documentId = documents.save(document).getId();
        when(embeddingService.generateEmbedding(anyString())).thenReturn(new float[1536]);
    }

    @ParameterizedTest
    @CsvSource({
            "POST, /api/v1/documents/test/{id}/chunk",
            "GET, /api/v1/documents/test/{id}/extract-text",
            "POST, /api/v1/rag/test/documents/{id}/embeddings",
            "GET, /api/v1/rag/test/documents/{id}/search?question=x",
            "GET, /api/v1/rag/test/documents/{id}/ask?question=x"
    })
    void anotherUsersDocumentLooksMissing(String method, String path) throws Exception {
        mvc.perform(request(HttpMethod.valueOf(method), path, documentId).header("Authorization", intruder))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("DOCUMENT_NOT_FOUND"));
    }

    @Test
    void ownerCanSearchTheirDocument() throws Exception {
        mvc.perform(get("/api/v1/rag/test/documents/{id}/search?question=x", documentId)
                        .header("Authorization", owner))
                .andExpect(status().isOk());
    }
}
