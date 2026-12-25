package com.neuronix.document;

import com.jayway.jsonpath.JsonPath;
import com.neuronix.document.repository.DocumentRepository;
import com.neuronix.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DocumentUploadTest extends IntegrationTest {

    @Autowired
    private DocumentRepository documents;
    private String bearer;

    @BeforeEach
    void signIn() throws Exception {
        bearer = registerAndGetBearer(uniqueEmail());
    }

    private ResultActions upload(String name, String content) throws Exception {
        return mvc.perform(multipart("/api/v1/documents")
                .file(new MockMultipartFile("file", name, "application/pdf", content.getBytes()))
                .header("Authorization", bearer));
    }

    @Test
    void storageKeyNeverContainsTheUsersFileName() throws Exception {
        String body = upload("../../etc/my report.pdf", "%PDF-1.7 content")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fileName").value("my report.pdf"))
                .andExpect(jsonPath("$.status").value("UPLOADED"))
                .andReturn().getResponse().getContentAsString();

        Integer id = JsonPath.read(body, "$.id");
        assertThat(documents.findById(id.longValue()).orElseThrow().getStoragePath())
                .matches("users/\\d+/documents/[0-9a-f-]{36}\\.pdf");
    }

    @Test
    void contentDecidesWhetherAFileIsAPdf() throws Exception {
        upload("fake.pdf", "<html>not a pdf</html>").andExpect(status().isBadRequest());
        upload("empty.pdf", "").andExpect(status().isBadRequest());
    }

    @Test
    void topKIsLimited() throws Exception {
        String body = upload("a.pdf", "%PDF-1.7").andReturn().getResponse().getContentAsString();
        Integer id = JsonPath.read(body, "$.id");
        for (int topK : new int[]{0, 21}) {
            mvc.perform(get("/api/v1/rag/test/documents/{id}/search?question=x&topK={k}", id, topK)
                    .header("Authorization", bearer)).andExpect(status().isBadRequest());
        }
    }
}
