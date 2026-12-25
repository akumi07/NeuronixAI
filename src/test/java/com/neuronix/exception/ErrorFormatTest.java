package com.neuronix.exception;

import com.neuronix.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ErrorFormatTest extends IntegrationTest {

    private static final String REGISTER = "/api/v1/auth/register";

    private static void expectError(ResultActions result, int status, String code, String path) throws Exception {
        result.andExpect(status().is(status))
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.error").value(code))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.path").value(path));
    }

    private ResultActions postJson(String path, String body) throws Exception {
        return mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void missingTokenIs401() throws Exception {
        expectError(mvc.perform(get("/api/v1/users/me")), 401, "UNAUTHORIZED", "/api/v1/users/me");
    }

    @Test
    void invalidTokenIs401() throws Exception {
        expectError(mvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer not-a-jwt")),
                401, "UNAUTHORIZED", "/api/v1/users/me");
    }

    @Test
    void tokenIsRejectedAfterLogout() throws Exception {
        String bearer = registerAndGetBearer(uniqueEmail());
        mvc.perform(post("/api/v1/auth/logout").header("Authorization", bearer)).andExpect(status().isNoContent());

        expectError(mvc.perform(get("/api/v1/users/me").header("Authorization", bearer)),
                401, "UNAUTHORIZED", "/api/v1/users/me");
    }

    @Test
    void invalidFieldsAre400WithFieldErrors() throws Exception {
        ResultActions result = postJson(REGISTER, credentials("not-an-email", "short"));

        expectError(result, 400, "VALIDATION_FAILED", REGISTER);
        result.andExpect(jsonPath("$.fieldErrors.email").isNotEmpty())
                .andExpect(jsonPath("$.fieldErrors.password").isNotEmpty());
    }

    @Test
    void malformedJsonIs400() throws Exception {
        expectError(postJson(REGISTER, "{oops"), 400, "BAD_REQUEST", REGISTER);
    }

    @Test
    void wrongPasswordIs401() throws Exception {
        String email = uniqueEmail();
        registerAndGetBearer(email);

        expectError(postJson("/api/v1/auth/login", credentials(email, "wrong-password")),
                401, "INVALID_CREDENTIALS", "/api/v1/auth/login");
    }

    @Test
    void duplicateEmailIs409() throws Exception {
        String email = uniqueEmail();
        registerAndGetBearer(email);

        expectError(postJson(REGISTER, credentials(email, PASSWORD)), 409, "EMAIL_ALREADY_EXISTS", REGISTER);
    }

    @Test
    void unknownRouteIs404() throws Exception {
        String bearer = registerAndGetBearer(uniqueEmail());

        expectError(mvc.perform(get("/api/v1/nope").header("Authorization", bearer)),
                404, "ENDPOINT_NOT_FOUND", "/api/v1/nope");
    }

    @Test
    void wrongMethodIs405() throws Exception {
        expectError(mvc.perform(get(REGISTER)), 405, "METHOD_NOT_ALLOWED", REGISTER);
    }

    @Test
    void anotherUsersConversationLooksMissing() throws Exception {
        when(llmClient.generateResponse(any())).thenReturn("Hello");
        String owner = registerAndGetBearer(uniqueEmail());
        String other = registerAndGetBearer(uniqueEmail());
        String body = mvc.perform(post("/api/v1/chat").header("Authorization", owner)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"Hi\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        Integer id = com.jayway.jsonpath.JsonPath.read(body, "$.conversationId");
        String path = "/api/v1/conversations/" + id + "/messages";

        mvc.perform(get(path).header("Authorization", owner)).andExpect(status().isOk());
        expectError(mvc.perform(get(path).header("Authorization", other)), 404, "CONVERSATION_NOT_FOUND", path);
    }

    @Test
    void unexpectedErrorsHideTheirDetails() throws Exception {
        when(llmClient.generateResponse(any())).thenThrow(new IllegalStateException("secret internal detail"));
        String bearer = registerAndGetBearer(uniqueEmail());

        ResultActions result = mvc.perform(post("/api/v1/chat").header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"Hi\"}"));

        expectError(result, 500, "INTERNAL_SERVER_ERROR", "/api/v1/chat");
        result.andExpect(content().string(not(containsString("secret internal detail"))));
    }
}
