package com.neuronix.auth;

import com.jayway.jsonpath.JsonPath;
import com.neuronix.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PasswordResetTest extends IntegrationTest {

    private static final String NEW_PASSWORD = "brand-new-password";

    @Autowired
    private JdbcTemplate jdbc;
    private String email;

    @BeforeEach
    void createAccount() throws Exception {
        email = uniqueEmail();
        registerAndGetBearer(email);
    }

    private ResultActions postAuth(String path, String json) throws Exception {
        return mvc.perform(post("/api/v1/auth/" + path).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions request(String address) throws Exception {
        return postAuth("forgot-password/request", "{\"email\":\"%s\"}".formatted(address));
    }

    private ResultActions verifyCode(String address, String code) throws Exception {
        return postAuth("forgot-password/verify-otp", "{\"email\":\"%s\",\"otp\":\"%s\"}".formatted(address, code));
    }

    private ResultActions reset(String token, String password, String confirm) throws Exception {
        return postAuth("forgot-password/reset", "{\"resetToken\":\"%s\",\"newPassword\":\"%s\",\"confirmPassword\":\"%s\"}"
                .formatted(token, password, confirm));
    }

    private String emailedCode() {
        ArgumentCaptor<String> text = ArgumentCaptor.captor();
        verify(emailSender, timeout(5000).atLeastOnce()).send(eq(email), any(), text.capture());
        Matcher code = Pattern.compile("\\b\\d{6}\\b").matcher(text.getValue());
        assertThat(code.find()).isTrue();
        return code.group();
    }

    private static String wrong(String code) {
        return code.equals("000000") ? "111111" : "000000";
    }

    private String resetToken() throws Exception {
        request(email).andExpect(status().isOk());
        return JsonPath.read(verifyCode(email, emailedCode()).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "$.resetToken");
    }

    @Test
    void fullResetChangesThePasswordOnce() throws Exception {
        String token = resetToken();

        reset(token, NEW_PASSWORD, NEW_PASSWORD).andExpect(status().isNoContent());

        postAuth("login", credentials(email, PASSWORD)).andExpect(status().isUnauthorized());
        postAuth("login", credentials(email, NEW_PASSWORD)).andExpect(status().isOk());
        reset(token, "another-password", "another-password").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("RESET_TOKEN_INVALID"));
    }

    @Test
    void unknownEmailGetsTheSameAnswersButNoEmail() throws Exception {
        String unknown = email.replace("user-", "uzer-");
        String known = request(email).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        emailedCode();

        request(unknown).andExpect(status().isOk()).andExpect(content().string(known));
        for (String address : new String[]{email, unknown}) {
            request(address).andExpect(status().isTooManyRequests())
                    .andExpect(header().exists("Retry-After"))
                    .andExpect(jsonPath("$.error").value("OTP_RESEND_TOO_SOON"));
        }
        verify(emailSender, after(500).never()).send(eq(unknown), any(), any());
    }

    @Test
    void codeStopsWorkingAfterFiveWrongGuesses() throws Exception {
        request(email).andExpect(status().isOk());
        String code = emailedCode();
        for (int i = 0; i < 4; i++) {
            verifyCode(email, wrong(code)).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error").value("OTP_INVALID"));
        }
        verifyCode(email, wrong(code)).andExpect(status().isTooManyRequests());

        verifyCode(email, code).andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error").value("OTP_ATTEMPTS_EXCEEDED"));
    }

    @Test
    void codeWorksOnlyOnceAndIsStoredHashed() throws Exception {
        request(email).andExpect(status().isOk());
        String code = emailedCode();
        assertThat(jdbc.queryForObject("select code_hash from otp_codes where email = ?", String.class, email))
                .hasSize(64).doesNotContain(code);

        verifyCode(email, code).andExpect(status().isOk());
        verifyCode(email, code).andExpect(status().isBadRequest());
    }

    @Test
    void expiredCodeAndTokenAreRejected() throws Exception {
        request(email).andExpect(status().isOk());
        String code = emailedCode();
        jdbc.update("update otp_codes set expires_at = now() - interval '1 second' where email = ?", email);
        verifyCode(email, code).andExpect(jsonPath("$.error").value("OTP_EXPIRED"));

        jdbc.update("update otp_codes set expires_at = now() + interval '1 minute' where email = ?", email);
        String token = JsonPath.read(verifyCode(email, code).andReturn().getResponse().getContentAsString(), "$.resetToken");
        jdbc.update("update otp_codes set expires_at = now() - interval '1 second' where email = ?", email);
        reset(token, NEW_PASSWORD, NEW_PASSWORD).andExpect(jsonPath("$.error").value("RESET_TOKEN_EXPIRED"));
    }

    @Test
    void atMostFiveCodesAnHour() throws Exception {
        for (int i = 0; i < 5; i++) {
            request(email).andExpect(status().isOk());
            jdbc.update("update otp_codes set last_sent_at = now() - interval '2 minutes' where email = ?", email);
        }
        request(email).andExpect(status().isTooManyRequests());
    }

    @Test
    void mismatchedPasswordsKeepTheTokenUsable() throws Exception {
        String token = resetToken();
        reset(token, NEW_PASSWORD, "different-one").andExpect(status().isBadRequest());
        reset(token, NEW_PASSWORD, NEW_PASSWORD).andExpect(status().isNoContent());
    }

    @Test
    void oldResetEndpointIsGone() throws Exception {
        String body = postAuth("forget-password", "{\"email\":\"%s\"}".formatted(email))
                .andExpect(status().isNotFound()).andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("accessToken");
        verify(emailSender, never()).send(eq(email), any(), any());
    }
}
