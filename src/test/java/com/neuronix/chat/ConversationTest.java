package com.neuronix.chat;

import com.jayway.jsonpath.JsonPath;
import com.neuronix.exception.AiUnavailableException;
import com.neuronix.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ConversationTest extends IntegrationTest {

    private static final String CONVERSATIONS = "/api/v1/conversations";

    @BeforeEach
    void signIn() throws Exception {
        bearer = registerAndGetBearer(uniqueEmail());
        when(llmClient.generateResponse(any())).thenReturn("Answer");
    }

    private ResultActions send(Integer conversationId, String message) throws Exception {
        return mvc.perform(post("/api/v1/chat").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                .content("{\"conversationId\":%s,\"message\":\"%s\"}".formatted(conversationId, message)));
    }

    private Integer start(String message) throws Exception {
        return JsonPath.read(send(null, message).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.conversationId");
    }

    @Test
    void listCanBePagedAndSearched() throws Exception {
        start("Plan a trip");
        start("Write a poem");
        start("Plan a launch");

        mvc.perform(get(CONVERSATIONS + "?size=2").header("Authorization", bearer))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].title").value("Plan a launch"))
                .andExpect(header().string("X-Has-More", "true"));
        mvc.perform(get(CONVERSATIONS + "?query=PLAN").header("Authorization", bearer))
                .andExpect(jsonPath("$", hasSize(2))).andExpect(header().string("X-Has-More", "false"));
        mvc.perform(get(CONVERSATIONS + "?size=1000").header("Authorization", bearer))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors.size").isNotEmpty());
    }

    @Test
    void messagesPageBackwardsButReadForwards() throws Exception {
        Integer id = start("First");
        send(id, "Second").andExpect(status().isOk());

        String body = mvc.perform(get(CONVERSATIONS + "/{id}/messages?size=2", id).header("Authorization", bearer))
                .andExpect(jsonPath("$[0].content").value("Second"))
                .andExpect(jsonPath("$[1].role").value("ASSISTANT"))
                .andExpect(header().string("X-Has-More", "true"))
                .andReturn().getResponse().getContentAsString();
        Integer oldest = JsonPath.read(body, "$[0].id");
        mvc.perform(get(CONVERSATIONS + "/{id}/messages?size=2&before={b}", id, oldest).header("Authorization", bearer))
                .andExpect(jsonPath("$[0].content").value("First"))
                .andExpect(header().string("X-Has-More", "false"));
    }

    @Test
    void renameAndDelete() throws Exception {
        Integer id = start("Old title");

        mvc.perform(patch(CONVERSATIONS + "/{id}", id).header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\" New title \"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.title").value("New title"));
        mvc.perform(delete(CONVERSATIONS + "/{id}", id).header("Authorization", bearer))
                .andExpect(status().isNoContent());
        mvc.perform(get(CONVERSATIONS + "/{id}/messages", id).header("Authorization", bearer))
                .andExpect(status().isNotFound());
    }

    @Test
    void othersCannotRenameDeleteOrContinue() throws Exception {
        Integer id = start("Private");
        bearer = registerAndGetBearer(uniqueEmail());

        mvc.perform(patch(CONVERSATIONS + "/{id}", id).header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"x\"}")).andExpect(status().isNotFound());
        mvc.perform(delete(CONVERSATIONS + "/{id}", id).header("Authorization", bearer))
                .andExpect(status().isNotFound());
        send(id, "hello").andExpect(status().isNotFound());
    }

    @Test
    void aFailedAnswerSavesNothing() throws Exception {
        Integer id = start("First");
        when(llmClient.generateResponse(any())).thenThrow(new AiUnavailableException(new RuntimeException("down")));

        send(id, "Lost").andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error").value("AI_UNAVAILABLE"));
        reset(llmClient); // now it sends no text at all
        send(id, "Lost").andExpect(status().isServiceUnavailable());
        mvc.perform(get(CONVERSATIONS + "/{id}/messages", id).header("Authorization", bearer))
                .andExpect(jsonPath("$", hasSize(2)));
    }

    @Test
    @SuppressWarnings("unchecked")
    void onlyRecentHistoryIsSentToTheModel() throws Exception {
        Integer id = start("message 0");
        for (int i = 1; i <= 12; i++) {
            send(id, "message " + i).andExpect(status().isOk());
        }

        ArgumentCaptor<List<org.springframework.ai.chat.messages.Message>> prompt = ArgumentCaptor.captor();
        verify(llmClient, atLeastOnce()).generateResponse(prompt.capture());
        assertThat(prompt.getValue()).hasSize(21);
        assertThat(prompt.getValue().getFirst().getText()).isEqualTo("message 2");
        assertThat(prompt.getValue().getLast().getText()).isEqualTo("message 12");
    }

    @Test
    void messageLengthIsLimited() throws Exception {
        send(null, "x".repeat(8001)).andExpect(status().isBadRequest());
    }
}
