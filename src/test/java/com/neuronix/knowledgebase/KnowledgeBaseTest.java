package com.neuronix.knowledgebase;

import com.jayway.jsonpath.JsonPath;
import com.neuronix.support.IntegrationTest;
import com.neuronix.support.Pdfs;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class KnowledgeBaseTest extends IntegrationTest {

    private static final String URL = "/api/v1/knowledge-bases";

    @BeforeEach
    void signIn() throws Exception {
        bearer = registerAndGetBearer(uniqueEmail());
    }

    private ResultActions call(HttpMethod method, String path) throws Exception {
        return mvc.perform(request(method, path).header("Authorization", bearer));
    }

    private ResultActions send(HttpMethod method, String path, String name) throws Exception {
        return mvc.perform(request(method, path).header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"%s\",\"description\":\" About it \"}".formatted(name)));
    }

    private String create(String name) throws Exception {
        String body = send(HttpMethod.POST, URL, name).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return URL + "/" + JsonPath.<Integer>read(body, "$.id");
    }

    @Test
    void createRenameListAndDelete() throws Exception {
        String biology = create(" Biology ");
        create("Art");
        call(HttpMethod.GET, biology).andExpect(jsonPath("$.name").value("Biology"))
                .andExpect(jsonPath("$.description").value("About it"))
                .andExpect(jsonPath("$.documentCount").value(0));

        send(HttpMethod.PUT, biology, "Chemistry").andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Chemistry"));
        call(HttpMethod.GET, URL).andExpect(jsonPath("$[0].name").value("Art"))
                .andExpect(jsonPath("$[1].name").value("Chemistry"))
                .andExpect(header().string("X-Has-More", "false"));
        call(HttpMethod.GET, URL + "?size=1").andExpect(jsonPath("$", hasSize(1)))
                .andExpect(header().string("X-Has-More", "true"));

        call(HttpMethod.DELETE, biology).andExpect(status().isNoContent());
        call(HttpMethod.GET, biology).andExpect(status().isNotFound());
    }

    @Test
    void namesMustBePresentAndUnique() throws Exception {
        String first = create("Notes");
        create("Other");
        send(HttpMethod.POST, URL, "NOTES").andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("KNOWLEDGE_BASE_NAME_TAKEN"));
        send(HttpMethod.PUT, first, "other").andExpect(status().isConflict());
        send(HttpMethod.PUT, first, "notes").andExpect(status().isOk());
        send(HttpMethod.POST, URL, " ").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.name").isNotEmpty());

        bearer = registerAndGetBearer(uniqueEmail());
        create("Notes");
    }

    @Test
    void oneDocumentCanBeInSeveralKnowledgeBases() throws Exception {
        String a = create("A");
        String b = create("B");
        long document = uploadPdf("a.pdf", Pdfs.withPages("Shared"));
        awaitStatus(document, "READY");
        for (String base : new String[]{a, b, a}) {
            call(HttpMethod.PUT, base + "/documents/" + document).andExpect(status().isNoContent());
        }

        call(HttpMethod.GET, a).andExpect(jsonPath("$.documentCount").value(1))
                .andExpect(jsonPath("$.readyDocumentCount").value(1));
        call(HttpMethod.DELETE, a + "/documents/" + document).andExpect(status().isNoContent());
        call(HttpMethod.GET, a + "/documents").andExpect(jsonPath("$", hasSize(0)));
        call(HttpMethod.GET, b + "/documents").andExpect(jsonPath("$[0].id").value(document));

        call(HttpMethod.DELETE, b).andExpect(status().isNoContent());
        call(HttpMethod.GET, "/api/v1/documents/" + document).andExpect(status().isOk());
    }

    @Test
    void uploadCanGoStraightIntoAKnowledgeBase() throws Exception {
        String base = create("Inbox");
        String id = base.substring(URL.length() + 1);
        byte[] pdf = Pdfs.withPages("Straight in");
        long existing = uploadPdf("a.pdf", pdf);

        mvc.perform(multipart("/api/v1/documents/batch")
                        .file(new MockMultipartFile("files", "a.pdf", "application/pdf", pdf))
                        .file(new MockMultipartFile("files", "b.pdf", "application/pdf", Pdfs.withPages("Second")))
                        .param("knowledgeBaseId", id).header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].document.id").value(existing));
        call(HttpMethod.GET, base).andExpect(jsonPath("$.documentCount").value(2));

        mvc.perform(multipart("/api/v1/documents").file(new MockMultipartFile("file", "c.pdf", null, pdf))
                        .param("knowledgeBaseId", "999999").header("Authorization", bearer))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.error").value("KNOWLEDGE_BASE_NOT_FOUND"));
    }

    @Test
    void othersCannotSeeOrUseThem() throws Exception {
        String base = create("Private");
        long document = uploadPdf("a.pdf", Pdfs.withPages("Private"));
        bearer = registerAndGetBearer(uniqueEmail());
        String mine = create("Mine");

        call(HttpMethod.GET, base).andExpect(status().isNotFound());
        call(HttpMethod.GET, base + "/documents").andExpect(status().isNotFound());
        send(HttpMethod.PUT, base, "Stolen").andExpect(status().isNotFound());
        call(HttpMethod.DELETE, base).andExpect(status().isNotFound());
        call(HttpMethod.PUT, mine + "/documents/" + document).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("DOCUMENT_NOT_FOUND"));
        call(HttpMethod.GET, URL).andExpect(jsonPath("$", hasSize(1)));
    }
}
