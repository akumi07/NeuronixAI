package com.neuronix.user;

import com.neuronix.support.IntegrationTest;
import com.neuronix.support.Pdfs;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.greaterThan;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DeleteDataTest extends IntegrationTest {

    private static final String[] LISTS = {"conversations", "documents", "knowledge-bases", "notifications"};

    private String other;

    @BeforeEach
    void twoUsersWithData() throws Exception {
        when(llmClient.generateResponse(any())).thenReturn("Answer");
        other = userWithData();
        bearer = userWithData();
    }

    @AfterEach
    void reset() {
        storage.failing = false;
    }

    private String userWithData() throws Exception {
        bearer = registerAndGetBearer(uniqueEmail());
        awaitStatus(uploadPdf("a.pdf", Pdfs.withPages("Text of " + bearer)), "READY");
        send("/api/v1/chat", "{\"message\":\"Hi\"}");
        send("/api/v1/knowledge-bases", "{\"name\":\"Work\"}");
        return bearer;
    }

    private void send(String path, String body) throws Exception {
        mvc.perform(post(path).header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().is2xxSuccessful());
    }

    private ResultActions deleteData(String password) throws Exception {
        return mvc.perform(delete("/api/v1/users/me/data").header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"%s\"}".formatted(password)));
    }

    private void expectEach(String user, int size) throws Exception {
        for (String list : LISTS) {
            mvc.perform(get("/api/v1/" + list).header("Authorization", user))
                    .andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(size)));
        }
    }

    @Test
    void deletesEverythingOfThisUserOnly() throws Exception {
        int files = storage.files.size();

        deleteData(PASSWORD).andExpect(status().isNoContent());

        expectEach(bearer, 0);
        expectEach(other, 1);
        assertThat(storage.files).hasSize(files - 1);
        mvc.perform(get("/api/v1/usage").header("Authorization", bearer))
                .andExpect(jsonPath("$.tokensUsed", greaterThan(0)));
    }

    @Test
    void needsThePassword() throws Exception {
        deleteData("wrong-password").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("CURRENT_PASSWORD_INCORRECT"));
        deleteData("").andExpect(status().isBadRequest());
        mvc.perform(delete("/api/v1/users/me/data")).andExpect(status().isUnauthorized());

        expectEach(bearer, 1);
    }

    @Test
    void canBeRepeatedWhenTheStorageFails() throws Exception {
        storage.failing = true;
        deleteData(PASSWORD).andExpect(status().isServiceUnavailable());
        expectEach(bearer, 1);

        storage.failing = false;
        deleteData(PASSWORD).andExpect(status().isNoContent());
        expectEach(bearer, 0);
    }
}
