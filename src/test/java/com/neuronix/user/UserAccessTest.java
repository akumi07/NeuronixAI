package com.neuronix.user;

import com.neuronix.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class UserAccessTest extends IntegrationTest {

    @Test
    void usersSeeOnlyThemselves() throws Exception {
        String email = uniqueEmail();
        String bearer = registerAndGetBearer(email);

        mvc.perform(get("/api/v1/users/me").header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.email").value(email));
        mvc.perform(get("/api/v1/users").header("Authorization", bearer)).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/users/1").header("Authorization", bearer)).andExpect(status().isNotFound());
    }

    @Test
    void accountsCannotBeCreatedOutsideRegister() throws Exception {
        mvc.perform(post("/api/v1/users").contentType(MediaType.APPLICATION_JSON)
                .content(credentials(uniqueEmail(), PASSWORD))).andExpect(status().isUnauthorized());
    }

    /** The last one has 40 characters but 80 bytes, more than BCrypt accepts. */
    @ParameterizedTest
    @ValueSource(strings = {"short", "        ", "éééééééééééééééééééééééééééééééééééééééé"})
    void unusablePasswordsAreRejected(String password) throws Exception {
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(credentials(uniqueEmail(), password)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors.password").isNotEmpty());
    }
}
