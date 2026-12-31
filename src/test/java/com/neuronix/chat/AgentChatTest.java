package com.neuronix.chat;

import com.jayway.jsonpath.JsonPath;
import com.neuronix.agent.AgentName;
import com.neuronix.agent.TurnEvent;
import com.neuronix.agent.TurnStoppedException;
import com.neuronix.exception.AiUnavailableException;
import com.neuronix.support.IntegrationTest;
import com.neuronix.support.Pdfs;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AgentChatTest extends IntegrationTest {

    private static final TurnEvent.Usage USAGE = new TurnEvent.Usage(100, 20);

    @Autowired
    private JdbcTemplate jdbc;
    private final CountDownLatch release = new CountDownLatch(1);

    @BeforeEach
    void signIn() throws Exception {
        bearer = registerAndGetBearer(uniqueEmail());
        agents.play((request, listener, control) -> {
            listener.accept(new TurnEvent.Route(AgentName.CODING, "You asked for code.", List.of()));
            listener.accept(new TurnEvent.Token("Hello "));
            listener.accept(new TurnEvent.Token("world"));
            return done("Hello world", "completed");
        });
    }

    @AfterEach
    void reset() {
        release.countDown();
        agents.reset();
    }

    private static TurnEvent.Done done(String answer, String status, TurnEvent.Citation... citations) {
        return TurnEvent.Done.of(answer, AgentName.CODING, "You asked for code.", List.of(citations), status, USAGE);
    }

    private ResultActions send(String path, String body) throws Exception {
        return mvc.perform(post(path).header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private Integer conversationOf(ResultActions result) throws Exception {
        return JsonPath.read(result.andExpect(status().isOk()).andReturn().getResponse().getContentAsString(),
                "$.conversationId");
    }

    private ResultActions messages(Object conversationId) throws Exception {
        return mvc.perform(get("/api/v1/conversations/{id}/messages", conversationId).header("Authorization", bearer));
    }

    private static String message(Object conversationId, String text) {
        return "{\"conversationId\":%s,\"message\":\"%s\"}".formatted(conversationId, text);
    }

    /** Writes one word and then waits until it is stopped. */
    private void playSlowAgent() {
        agents.play((request, listener, control) -> {
            listener.accept(new TurnEvent.Route(AgentName.PLANNING, "Plan", List.of()));
            listener.accept(new TurnEvent.Token("Partial"));
            await().atMost(20, TimeUnit.SECONDS).until(() -> control.isStopped() || release.getCount() == 0);
            throw new TurnStoppedException();
        });
    }

    private static String text(MvcResult stream) throws Exception {
        return stream.getResponse().getContentAsString();
    }

    private MvcResult stream(String body) throws Exception {
        return send("/api/v1/chat/stream", body).andExpect(status().isOk()).andReturn();
    }

    @Test
    void theAnswerIsStreamedAndSaved() throws Exception {
        MvcResult stream = stream("{\"message\":\"Write code\",\"agent\":\"coding\"}");
        await().untilAsserted(() -> assertThat(text(stream)).contains("event:done"));

        assertThat(text(stream)).containsSubsequence(
                "event:start", "event:route", "\"agent\":\"coding\",\"routeReason\":\"You asked for code.\"",
                "event:token", "Hello ", "event:token", "world", "event:done", "\"status\":\"COMPLETED\"");
        assertThat(agents.requests.getFirst().selectedAgent()).isEqualTo(AgentName.CODING);
        messages(agents.requests.getFirst().conversationId())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].agent").doesNotExist())
                .andExpect(jsonPath("$[1].content").value("Hello world"))
                .andExpect(jsonPath("$[1].agent").value("coding"))
                .andExpect(jsonPath("$[1].routeReason").value("You asked for code."));
    }

    @Test
    void citationsNameTheDocumentButNeverSomeoneElses() throws Exception {
        long foreign = uploadPdf("foreign.pdf", Pdfs.withPages("Secret"));
        bearer = registerAndGetBearer(uniqueEmail());
        long own = uploadPdf("handbook.pdf", Pdfs.withPages("Vacation"));
        agents.play((request, listener, control) -> done("25 days [1]", "completed",
                new TurnEvent.Citation(1, own, 3, 7L, "25 days"), new TurnEvent.Citation(2, foreign, 1, 8L, "x")));

        Integer id = conversationOf(send("/api/v1/chat", "{\"message\":\"Vacation?\"}")
                .andExpect(jsonPath("$.response").value("25 days [1]")));
        messages(id).andExpect(jsonPath("$[1].citations", hasSize(1)))
                .andExpect(jsonPath("$[1].citations[0].documentName").value("handbook.pdf"))
                .andExpect(jsonPath("$[1].citations[0].page").value(3));
    }

    @Test
    void aRunningAnswerCanBeStoppedAndContinued() throws Exception {
        playSlowAgent();
        MvcResult stream = stream("{\"message\":\"Plan\"}");
        await().untilAsserted(() -> assertThat(text(stream)).contains("Partial"));
        Long id = agents.requests.getFirst().conversationId();

        messages(id).andExpect(jsonPath("$[1].status").value("RUNNING"));
        send("/api/v1/chat", message(id, "Hurry")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("CONVERSATION_BUSY"));
        String owner = bearer;
        bearer = registerAndGetBearer(uniqueEmail());
        send("/api/v1/conversations/" + id + "/stop", "").andExpect(status().isNotFound());
        bearer = owner;
        send("/api/v1/conversations/" + id + "/stop", "").andExpect(status().isNoContent());

        await().untilAsserted(() -> assertThat(text(stream)).contains("event:done", "\"status\":\"INTERRUPTED\""));
        messages(id).andExpect(jsonPath("$[1].content").value("Partial"));

        agents.play((request, listener, control) -> done("The rest", "completed"));
        send("/api/v1/chat", message(id, "Continue, please.")).andExpect(status().isOk());
        assertThat(agents.requests.getLast().resume()).isFalse(); // not exactly "continue"
        jdbc.update("update messages set status = 'INTERRUPTED' where role = 'ASSISTANT' and conversation_id = ?", id);
        send("/api/v1/chat", message(id, " continue ")).andExpect(status().isOk());
        assertThat(agents.requests.getLast().resume()).isTrue();
        send("/api/v1/chat", message(id, "continue")).andExpect(status().isOk());
        assertThat(agents.requests.getLast().resume()).isFalse(); // the last answer is complete
    }

    @Test
    void anAnswerOfACrashedServerCanBeContinued() throws Exception {
        Integer id = conversationOf(send("/api/v1/chat", "{\"message\":\"Hi\"}"));
        jdbc.update("update messages set status = 'RUNNING', content = '' "
                + "where role = 'ASSISTANT' and conversation_id = ?", id);
        send("/api/v1/chat", message(id, "continue")).andExpect(status().isConflict()); // it may still be working
        jdbc.update("update conversations set updated_at = updated_at - interval '1 hour' where id = ?", id);

        send("/api/v1/chat", message(id, "continue")).andExpect(status().isOk());
        assertThat(agents.requests.getLast().resume()).isTrue();
        assertThat(agents.requests.getLast().history()).hasSize(1); // the empty answer is left out
    }

    @Test
    void aFailureKeepsWhatWasWrittenOrNothingAtAll() throws Exception {
        agents.play((request, listener, control) -> {
            throw new AiUnavailableException(null);
        });
        MvcResult stream = stream("{\"message\":\"Hi\"}");
        await().untilAsserted(() -> assertThat(text(stream)).contains("event:error", "AI_UNAVAILABLE"));
        mvc.perform(get("/api/v1/conversations").header("Authorization", bearer))
                .andExpect(jsonPath("$", hasSize(0)));

        agents.play((request, listener, control) -> {
            listener.accept(new TurnEvent.Token("Half an ans"));
            throw new AiUnavailableException(null);
        });
        send("/api/v1/chat", "{\"message\":\"Hi\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.message.status").value("INTERRUPTED"))
                .andExpect(jsonPath("$.response").value("Half an ans"));
    }

    @Test
    void deletingAConversationStopsItAndIsPassedOn() throws Exception {
        playSlowAgent();
        MvcResult stream = stream("{\"message\":\"Plan\"}");
        await().untilAsserted(() -> assertThat(text(stream)).contains("Partial"));
        Long id = agents.requests.getFirst().conversationId();

        mvc.perform(delete("/api/v1/conversations/{id}", id).header("Authorization", bearer))
                .andExpect(status().isNoContent());

        await().untilAsserted(() -> assertThat(agents.forgotten).contains(id));
        await().untilAsserted(() -> assertThat(text(stream)).contains("CONVERSATION_NOT_FOUND"));
    }

    @Test
    void aUserCanRunThreeTasksAtATime() throws Exception {
        playSlowAgent();
        for (int i = 0; i < 3; i++) {
            stream("{\"message\":\"Plan\"}");
        }
        send("/api/v1/chat/stream", "{\"message\":\"Plan\"}").andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error").value("TOO_MANY_RUNNING_TASKS"));
    }

    @Test
    void badRequestsAreNormalErrors() throws Exception {
        send("/api/v1/chat/stream", "{\"message\":\" \"}").andExpect(status().isBadRequest());
        send("/api/v1/chat/stream", "{\"message\":\"Hi\",\"agent\":\"hacker\"}").andExpect(status().isBadRequest());
        send("/api/v1/chat/stream", message(999_999, "Hi")).andExpect(status().isNotFound());
    }

    @Test
    void withoutTheAiServiceThereAreNoAgents() throws Exception {
        agents.reset();
        send("/api/v1/chat", "{\"message\":\"Hi\",\"agent\":\"research\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("AGENTS_TURNED_OFF"));
    }
}
