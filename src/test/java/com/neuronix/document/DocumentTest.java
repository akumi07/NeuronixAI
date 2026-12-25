package com.neuronix.document;

import com.jayway.jsonpath.JsonPath;
import com.neuronix.support.IntegrationTest;
import com.neuronix.support.Pdfs;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DocumentTest extends IntegrationTest {

    private static final String DOCUMENTS = "/api/v1/documents";

    @Autowired
    private JdbcTemplate jdbc;
    private String email;

    @BeforeEach
    void signIn() throws Exception {
        email = uniqueEmail();
        bearer = registerAndGetBearer(email);
    }

    @AfterEach
    void repair() {
        embeddingModel.failing = false;
        storage.failing = false;
    }

    private static MockMultipartFile file(String field, String name, byte[] content) {
        return new MockMultipartFile(field, name, "application/pdf", content);
    }

    private ResultActions getDocument(long id) throws Exception {
        return mvc.perform(get(DOCUMENTS + "/{id}", id).header("Authorization", bearer));
    }

    private ResultActions process(long id) throws Exception {
        return mvc.perform(post(DOCUMENTS + "/{id}/process", id).header("Authorization", bearer));
    }

    private int chunks(long id) {
        return jdbc.queryForObject("select count(*) from document_chunks where document_id = ?", Integer.class, id);
    }

    @Test
    void uploadedPdfBecomesSearchable() throws Exception {
        long id = uploadPdf("../../etc/my report.pdf", Pdfs.withPages("Alpha", "", "Gamma"));

        awaitStatus(id, "READY");
        getDocument(id)
                .andExpect(jsonPath("$.fileName").value("my report.pdf"))
                .andExpect(jsonPath("$.pageCount").value(3))
                .andExpect(jsonPath("$.chunkCount").value(2))
                .andExpect(jsonPath("$.failureReason").doesNotExist());
        assertThat(jdbc.queryForList(
                "select page_number from document_chunks where document_id = ? and embedding is not null "
                        + "order by chunk_index", Integer.class, id)).containsExactly(1, 3);
        assertThat(jdbc.queryForObject("select storage_path from documents where id = ?", String.class, id))
                .matches("users/\\d+/documents/[0-9a-f-]{36}\\.pdf");
    }

    @Test
    void theSameFileIsStoredOnce() throws Exception {
        byte[] pdf = Pdfs.withPages("Same " + UUID.randomUUID());
        int before = storage.files.size();

        long first = uploadPdf("a.pdf", pdf);

        assertThat(uploadPdf("b.pdf", pdf)).isEqualTo(first);
        assertThat(storage.files).hasSize(before + 1);
    }

    @Test
    void parallelUploadsOfOneFileCreateOneDocument() throws Exception {
        byte[] pdf = Pdfs.withPages("Parallel " + UUID.randomUUID());
        int before = storage.files.size();
        try (var pool = Executors.newFixedThreadPool(4)) {
            Callable<Long> upload = () -> uploadPdf("a.pdf", pdf);
            var ids = pool.invokeAll(List.of(upload, upload, upload, upload));
            for (var id : ids) {
                assertThat(id.get()).isEqualTo(ids.getFirst().get());
            }
        }
        assertThat(storage.files).hasSize(before + 1);
    }

    @Test
    void batchReportsEachFile() throws Exception {
        mvc.perform(multipart(DOCUMENTS + "/batch")
                        .file(file("files", "good.pdf", Pdfs.withPages("Good")))
                        .file(file("files", "fake.pdf", "<html>".getBytes()))
                        .file(file("files", "empty.pdf", new byte[0]))
                        .header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].document.id").isNumber())
                .andExpect(jsonPath("$[1].fileName").value("fake.pdf"))
                .andExpect(jsonPath("$[1].error").value("BAD_REQUEST"))
                .andExpect(jsonPath("$[2].error").value("BAD_REQUEST"));

        var tooMany = multipart(DOCUMENTS + "/batch");
        for (int i = 0; i < 11; i++) {
            tooMany.file(file("files", i + ".pdf", Pdfs.withPages("x" + i)));
        }
        mvc.perform(tooMany.header("Authorization", bearer)).andExpect(status().isBadRequest());
    }

    @Test
    void theLimitPerUserIsEnforced() throws Exception {
        jdbc.update("insert into documents (user_id, file_name, file_type, status) "
                + "select u.id, 'x.pdf', 'application/pdf', 'READY' from users u, generate_series(1, 100) "
                + "where u.email = ?", email);

        mvc.perform(multipart(DOCUMENTS).file(file("file", "a.pdf", Pdfs.withPages("One more")))
                        .header("Authorization", bearer))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("DOCUMENT_LIMIT_REACHED"));
        mvc.perform(get(DOCUMENTS + "?size=60").header("Authorization", bearer))
                .andExpect(jsonPath("$", hasSize(60))).andExpect(header().string("X-Has-More", "true"));
    }

    @Test
    void unreadableFileFailsWithAReason() throws Exception {
        long id = uploadPdf("scan.pdf", Pdfs.withPages("", ""));

        awaitStatus(id, "FAILED");
        getDocument(id).andExpect(jsonPath("$.failureReason").value(startsWith("This PDF contains no text")));
    }

    @Test
    void failedProcessingCanBeRetriedWithoutDuplicates() throws Exception {
        embeddingModel.failing = true;
        long id = uploadPdf("a.pdf", Pdfs.withPages("Retry", "me"));
        awaitStatus(id, "FAILED");
        assertThat(chunks(id)).isZero();

        embeddingModel.failing = false;
        process(id).andExpect(status().isAccepted()).andExpect(jsonPath("$.status").value("QUEUED"));
        awaitStatus(id, "READY");
        assertThat(chunks(id)).isEqualTo(2);
        process(id).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("DOCUMENT_ALREADY_PROCESSED"));
    }

    @Test
    void interruptedProcessingCanBeRestartedLater() throws Exception {
        long id = uploadPdf("a.pdf", Pdfs.withPages("Interrupted"));
        awaitStatus(id, "READY");
        jdbc.update("update documents set status = 'PROCESSING', status_changed_at = now() where id = ?", id);
        process(id).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("DOCUMENT_BEING_PROCESSED"));

        jdbc.update("update documents set status_changed_at = now() - interval '11 minutes' where id = ?", id);
        process(id).andExpect(status().isAccepted());
        awaitStatus(id, "READY");
        assertThat(chunks(id)).isEqualTo(1);
    }

    @Test
    void deleteRemovesFileAndChunksAndSurvivesStorageProblems() throws Exception {
        long id = uploadPdf("a.pdf", Pdfs.withPages("Delete me " + UUID.randomUUID()));
        awaitStatus(id, "READY");
        String key = jdbc.queryForObject("select storage_path from documents where id = ?", String.class, id);

        storage.failing = true;
        mvc.perform(delete(DOCUMENTS + "/{id}", id).header("Authorization", bearer))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error").value("STORAGE_UNAVAILABLE"));
        getDocument(id).andExpect(status().isOk());

        storage.failing = false;
        mvc.perform(delete(DOCUMENTS + "/{id}", id).header("Authorization", bearer)).andExpect(status().isNoContent());
        getDocument(id).andExpect(status().isNotFound());
        assertThat(chunks(id)).isZero();
        assertThat(storage.files).doesNotContainKey(key);
    }

    @ParameterizedTest
    @CsvSource({
            "GET, /api/v1/documents/{id}",
            "DELETE, /api/v1/documents/{id}",
            "POST, /api/v1/documents/{id}/process",
            "GET, /api/v1/rag/test/documents/{id}/search?question=x",
            "GET, /api/v1/rag/test/documents/{id}/ask?question=x"
    })
    void anotherUsersDocumentLooksMissing(String method, String path) throws Exception {
        long id = uploadPdf("private.pdf", Pdfs.withPages("Private"));
        String intruder = registerAndGetBearer(uniqueEmail());

        mvc.perform(request(HttpMethod.valueOf(method), path, id).header("Authorization", intruder))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("DOCUMENT_NOT_FOUND"));
        mvc.perform(get(DOCUMENTS).header("Authorization", intruder)).andExpect(jsonPath("$", hasSize(0)));
    }
}
