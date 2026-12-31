package com.neuronix.chat;

import com.jayway.jsonpath.JsonPath;
import com.neuronix.agent.AgentName;
import com.neuronix.agent.TurnEvent;
import com.neuronix.agent.TurnRequest;
import com.neuronix.agent.TurnStoppedException;
import com.neuronix.exception.AiUnavailableException;
import com.neuronix.support.IntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Going on with a stopped answer: one question, one answer, nothing lost, nothing twice. */
class ContinueTest extends IntegrationTest {

    private static final List<AgentName> TEAM = List.of(AgentName.PLANNING, AgentName.CODING);
    private static final String PLAN = "## Plan\n\nStep one\n\n";

    private Integer conversation;

    /** Planning is finished; coding was stopped in the middle. */
    @BeforeEach
    void stopATeamTask() throws Exception {
        bearer = registerAndGetBearer(uniqueEmail());
        agents.play((request, listener, control) -> {
            listener.accept(new TurnEvent.Route(AgentName.CODING, "Plan and code", TEAM));
            listener.accept(new TurnEvent.Usage(400, 0));
            listener.accept(new TurnEvent.Stage(AgentName.PLANNING, "started", null));
            listener.accept(new TurnEvent.Token(PLAN));
            listener.accept(new TurnEvent.Stage(AgentName.PLANNING, "completed", step(AgentName.PLANNING)));
            listener.accept(new TurnEvent.Usage(1000, 50));
            listener.accept(new TurnEvent.Token("## Code\n\nline 1\nlin"));
            throw new TurnStoppedException();
        });
        String body = mvc.perform(post("/api/v1/chat").header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"Plan and code a clock\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        conversation = JsonPath.read(body, "$.conversationId");
        agents.requests.clear();
    }

    @AfterEach
    void reset() {
        agents.reset();
    }

    private static TurnEvent.Step step(AgentName agent) {
        return new TurnEvent.Step("t-1", agent, "completed", List.of(), "2026-12-31T10:00:00Z",
                "2026-12-31T10:00:02Z", 600, 50, null);
    }

    private static TurnEvent.Done rest(String text) {
        return new TurnEvent.Done(text, AgentName.CODING, "Plan and code", List.of(), List.of(), TEAM, TEAM,
                List.of(step(AgentName.PLANNING), step(AgentName.CODING)), "completed", new TurnEvent.Usage(200, 10));
    }

    private ResultActions continueAnswer() throws Exception {
        return mvc.perform(post("/api/v1/chat/{id}/continue", conversation).header("Authorization", bearer));
    }

    private String continueToTheEnd() throws Exception {
        MvcResult stream = continueAnswer().andExpect(status().isOk()).andReturn();
        await().untilAsserted(() -> assertThat(stream.getResponse().getContentAsString())
                .containsAnyOf("event:done", "event:error"));
        return stream.getResponse().getContentAsString();
    }

    private ResultActions messages() throws Exception {
        return mvc.perform(get("/api/v1/conversations/{id}/messages", conversation).header("Authorization", bearer))
                .andExpect(jsonPath("$", hasSize(2))); // never a message "continue"
    }

    private ResultActions usage() throws Exception {
        return mvc.perform(get("/api/v1/usage").header("Authorization", bearer));
    }

    @Test
    void aStoppedAnswerKeepsItsStepsAndItsTokensCount() throws Exception {
        messages().andExpect(jsonPath("$[1].status").value("INTERRUPTED"))
                .andExpect(jsonPath("$[1].team", hasSize(2)))
                .andExpect(jsonPath("$[1].stages", hasSize(1)))
                .andExpect(jsonPath("$[1].steps[0].agent").value("planning"))
                .andExpect(jsonPath("$[1].steps[0].inputTokens").value(600));
        usage().andExpect(jsonPath("$.tokensUsed").value(1050 + "## Code\n\nline 1\nlin".length() / 4));
    }

    @Test
    void theSameAnswerGoesOn() throws Exception {
        agents.play((request, listener, control) -> {
            listener.accept(new TurnEvent.Route(AgentName.CODING, "Plan and code", TEAM));
            listener.accept(new TurnEvent.Resume("## Code\n\nline 1\n".length(), false));
            listener.accept(new TurnEvent.Token("line 2"));
            return rest("line 2");
        });
        String events = continueToTheEnd();

        TurnRequest request = agents.requests.getFirst();
        assertThat(request.message()).isEqualTo("Plan and code a clock");
        assertThat(request.resume()).isTrue();
        assertThat(request.partialAnswer()).isEqualTo("## Code\n\nline 1\nlin");
        assertThat(request.history()).isEmpty();
        assertThat(events).contains("{\"keep\":%d,\"restarted\":false}".formatted(
                (PLAN + "## Code\n\nline 1\n").length()));
        messages().andExpect(jsonPath("$[0].content").value("Plan and code a clock"))
                .andExpect(jsonPath("$[1].content").value(PLAN + "## Code\n\nline 1\nline 2"))
                .andExpect(jsonPath("$[1].status").value("COMPLETED"))
                .andExpect(jsonPath("$[1].steps", hasSize(2)));

        continueAnswer().andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("NOTHING_TO_CONTINUE"));
    }

    @Test
    void ifTheTaskIsGoneTheAnswerIsReplaced() throws Exception {
        agents.play((request, listener, control) -> {
            listener.accept(new TurnEvent.Resume(0, true));
            listener.accept(new TurnEvent.Token("All new"));
            return rest("All new");
        });
        continueToTheEnd();
        messages().andExpect(jsonPath("$[1].content").value("All new"));
    }

    @Test
    void aFailureChangesNothingAndCanBeRepeated() throws Exception {
        agents.play((request, listener, control) -> {
            listener.accept(new TurnEvent.Resume(0, false));
            listener.accept(new TurnEvent.Usage(300, 0));
            throw new AiUnavailableException(null);
        });
        assertThat(continueToTheEnd()).contains("AI_UNAVAILABLE");
        messages().andExpect(jsonPath("$[1].status").value("INTERRUPTED"))
                .andExpect(jsonPath("$[1].content").value(PLAN + "## Code\n\nline 1\nlin"));
        usage().andExpect(jsonPath("$.tokensUsed").value(1050 + 4 + 300)); // the provider was paid for them

        agents.play((request, listener, control) -> {
            listener.accept(new TurnEvent.Resume(0, false));
            listener.accept(new TurnEvent.Token("again"));
            throw new TurnStoppedException();
        });
        continueToTheEnd();
        messages().andExpect(jsonPath("$[1].content").value(PLAN + "again"))
                .andExpect(jsonPath("$[1].stages", hasSize(1)));
        agents.play((request, listener, control) -> rest(""));
        continueToTheEnd();
        assertThat(agents.requests.getLast().partialAnswer()).isEqualTo("again");
    }

    @Test
    void twoClicksContinueOnce() throws Exception {
        agents.play((request, listener, control) -> {
            await().until(control::isStopped);
            throw new TurnStoppedException();
        });
        MvcResult first = continueAnswer().andExpect(status().isOk()).andReturn();
        continueAnswer().andExpect(status().isConflict()).andExpect(jsonPath("$.error").value("CONVERSATION_BUSY"));

        for (int i = 0; i < 2; i++) { // stopping twice does no harm
            mvc.perform(post("/api/v1/conversations/{id}/stop", conversation).header("Authorization", bearer))
                    .andExpect(status().isNoContent());
        }
        await().untilAsserted(() -> assertThat(first.getResponse().getContentAsString()).contains("event:done"));
        messages().andExpect(jsonPath("$[1].status").value("INTERRUPTED"))
                .andExpect(jsonPath("$[1].content").value(PLAN + "## Code\n\nline 1\nlin"));
        assertThat(agents.requests).hasSize(1);
    }

    @Test
    void nobodyElseCanContinueIt() throws Exception {
        bearer = registerAndGetBearer(uniqueEmail());
        continueAnswer().andExpect(status().isNotFound());
        assertThat(agents.requests).isEmpty();
    }
}
