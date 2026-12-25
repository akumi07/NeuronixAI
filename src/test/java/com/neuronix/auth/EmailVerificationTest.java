package com.neuronix.auth;

import com.neuronix.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@TestPropertySource(properties = "app.auth.email-verification-enabled=true")
class EmailVerificationTest extends IntegrationTest {

    private ResultActions postAuth(String path, String json) throws Exception {
        return mvc.perform(post("/api/v1/auth/" + path).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    @Test
    void accountWorksOnlyAfterTheEmailIsVerified() throws Exception {
        String email = uniqueEmail();
        postAuth("register", credentials(email, PASSWORD)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_VERIFICATION"))
                .andExpect(jsonPath("$.accessToken").doesNotExist());
        postAuth("login", credentials(email, PASSWORD)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("EMAIL_NOT_VERIFIED"));
        postAuth("login", credentials(email, "wrong-password")).andExpect(status().isUnauthorized());

        ArgumentCaptor<String> text = ArgumentCaptor.captor();
        verify(emailSender, timeout(5000)).send(eq(email), any(), text.capture());
        String code = text.getValue().replaceAll("(?s).*?(\\d{6}).*", "$1");
        postAuth("verify-email-otp", "{\"email\":\"%s\",\"otp\":\"%s\"}".formatted(email, code))
                .andExpect(status().isOk()).andExpect(jsonPath("$.accessToken").isNotEmpty());

        postAuth("login", credentials(email, PASSWORD)).andExpect(status().isOk());
        postAuth("register", credentials(email, PASSWORD)).andExpect(status().isConflict());
    }
}
