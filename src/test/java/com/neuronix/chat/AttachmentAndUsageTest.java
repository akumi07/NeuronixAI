package com.neuronix.chat;

import com.jayway.jsonpath.JsonPath;
import com.neuronix.agent.AgentName;
import com.neuronix.agent.TurnEvent;
import com.neuronix.support.IntegrationTest;
import com.neuronix.support.Pdfs;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AttachmentAndUsageTest extends IntegrationTest {

    private long tokens = 10;

    @BeforeEach
    void signIn() throws Exception {
        bearer = registerAndGetBearer(uniqueEmail());
        agents.play((request, listener, control) -> new TurnEvent.Done("ok", AgentName.GENERAL, "r", List.of(),
                List.of(), List.of(), "completed", new TurnEvent.Usage(tokens, 5)));
    }

    @AfterEach
    void reset() {
        agents.reset();
    }

    private ResultActions chat(Object conversationId, String attachments) throws Exception {
        return mvc.perform(post("/api/v1/chat").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                .content("{\"conversationId\":%s,\"message\":\"Hi\",\"attachments\":%s}"
                        .formatted(conversationId, attachments)));
    }

    private ResultActions read(String path) throws Exception {
        return mvc.perform(get(path).header("Authorization", bearer));
    }

    private long ready(String name) throws Exception {
        long id = uploadPdf(name, Pdfs.withPages("Text of " + name));
        awaitStatus(id, "READY");
        return id;
    }

    private Integer knowledgeBaseWith(long documentId) throws Exception {
        String body = mvc.perform(post("/api/v1/knowledge-bases").header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Work\"}"))
                .andExpect(status().is2xxSuccessful()).andReturn().getResponse().getContentAsString();
        Integer id = JsonPath.read(body, "$.id");
        mvc.perform(put("/api/v1/knowledge-bases/{id}/documents/{document}", id, documentId)
                .header("Authorization", bearer)).andExpect(status().is2xxSuccessful());
        return id;
    }

    @Test
    void attachmentsStayUntilTheyAreChanged() throws Exception {
        long inBase = ready("a.pdf");
        long single = ready("b.pdf");
        long failed = uploadPdf("scan.pdf", Pdfs.withPages(""));
        awaitStatus(failed, "FAILED");
        Integer base = knowledgeBaseWith(inBase);

        Integer id = JsonPath.read(chat(null, "{\"knowledgeBaseIds\":[%d],\"documentIds\":[%d,%d,%d]}"
                .formatted(base, single, inBase, failed)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.conversationId");
        assertThat(agents.requests.getLast().documentIds()).containsExactlyInAnyOrder(inBase, single);

        chat(id, "null").andExpect(status().isOk());
        assertThat(agents.requests.getLast().documentIds()).containsExactlyInAnyOrder(inBase, single);
        read("/api/v1/conversations/" + id + "/attachments")
                .andExpect(jsonPath("$.knowledgeBaseIds", hasSize(1)))
                .andExpect(jsonPath("$.documentIds", containsInAnyOrder((int) inBase, (int) single, (int) failed)));

        chat(id, "{}").andExpect(status().isOk());
        assertThat(agents.requests.getLast().documentIds()).isEmpty();
    }

    @Test
    void onlyOwnAndReadyDocumentsCanBeUsed() throws Exception {
        long foreign = ready("foreign.pdf");
        Integer foreignBase = knowledgeBaseWith(foreign);
        Integer foreignChat = JsonPath.read(chat(null, "null").andReturn().getResponse().getContentAsString(),
                "$.conversationId");
        bearer = registerAndGetBearer(uniqueEmail());
        agents.requests.clear();

        chat(null, "{\"documentIds\":[%d]}".formatted(foreign)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("DOCUMENT_NOT_FOUND"));
        chat(null, "{\"knowledgeBaseIds\":[%d]}".formatted(foreignBase)).andExpect(status().isNotFound());
        read("/api/v1/conversations/" + foreignChat + "/attachments").andExpect(status().isNotFound());

        long failed = uploadPdf("scan.pdf", Pdfs.withPages(""));
        awaitStatus(failed, "FAILED");
        chat(null, "{\"documentIds\":[%d]}".formatted(failed)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("DOCUMENTS_NOT_READY"));

        assertThat(agents.requests).isEmpty();
        read("/api/v1/conversations").andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void theDailyTokenLimitIsPerUser() throws Exception {
        chat(null, "null").andExpect(status().isOk());
        read("/api/v1/usage").andExpect(jsonPath("$.tokensUsed").value(15))
                .andExpect(jsonPath("$.tokensPerDay").value(100_000))
                .andExpect(jsonPath("$.messages").value(1))
                .andExpect(jsonPath("$.maxDocuments").value(100));

        tokens = 100_000;
        chat(null, "null").andExpect(status().isOk());
        chat(null, "null").andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error").value("DAILY_LIMIT_REACHED"))
                .andExpect(header().exists("Retry-After"));

        bearer = registerAndGetBearer(uniqueEmail());
        chat(null, "null").andExpect(status().isOk());
    }
}
