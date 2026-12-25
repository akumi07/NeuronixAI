package com.neuronix.ratelimit;

import com.neuronix.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The test profile allows 20 chat messages per minute. */
class UserRateLimitTest extends IntegrationTest {

    private ResultActions chat(String bearer) throws Exception {
        return mvc.perform(post("/api/v1/chat").header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"hi\"}"));
    }

    @Test
    void chatIsLimitedPerUserAndNothingElseIsBlocked() throws Exception {
        when(llmClient.generateResponse(any())).thenReturn("hello");
        String busy = registerAndGetBearer(uniqueEmail());
        for (int i = 0; i < 20; i++) {
            chat(busy).andExpect(status().isOk());
        }

        chat(busy).andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.error").value("RATE_LIMITED"));
        mvc.perform(get("/api/v1/conversations").header("Authorization", busy)).andExpect(status().isOk());
        chat(registerAndGetBearer(uniqueEmail())).andExpect(status().isOk());
    }
}
