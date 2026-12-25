package com.neuronix.auth;

import com.jayway.jsonpath.JsonPath;
import com.neuronix.session.RefreshCookie;
import com.neuronix.support.IntegrationTest;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SessionTest extends IntegrationTest {

    private static final String AUTH = "/api/v1/auth/";

    @Autowired
    private JdbcTemplate jdbc;
    private String email;
    private Cookie cookie;
    private String bearer;

    @BeforeEach
    void register() throws Exception {
        email = uniqueEmail();
        adopt(mvc.perform(post(AUTH + "register").contentType(MediaType.APPLICATION_JSON)
                .content(credentials(email, PASSWORD))).andExpect(status().isOk()).andReturn());
    }

    private void adopt(MvcResult result) throws Exception {
        cookie = result.getResponse().getCookie(RefreshCookie.NAME);
        bearer = "Bearer " + JsonPath.<String>read(result.getResponse().getContentAsString(), "$.accessToken");
    }

    private ResultActions refresh(Cookie with) throws Exception {
        return mvc.perform(post(AUTH + "refresh").cookie(with));
    }

    private ResultActions me() throws Exception {
        return mvc.perform(get("/api/v1/users/me").header("Authorization", bearer));
    }

    private ResultActions changePassword(String current) throws Exception {
        return mvc.perform(post(AUTH + "change-password").header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"%s\",\"newPassword\":\"brand-new-password\"}".formatted(current)));
    }

    @Test
    void cookieIsProtectedAndTokenIsStoredHashed() {
        assertThat(cookie.isHttpOnly()).isTrue();
        assertThat(cookie.getPath()).isEqualTo("/api/v1/auth");
        assertThat(cookie.getAttribute("SameSite")).isEqualTo("Strict");
        assertThat(jdbc.queryForObject("select count(*) from refresh_tokens where token_hash = ?",
                Integer.class, cookie.getValue())).isZero();
    }

    @Test
    void refreshReplacesTheToken() throws Exception {
        Cookie first = cookie;
        adopt(refresh(first).andExpect(status().isOk()).andReturn());

        assertThat(cookie.getValue()).isNotEqualTo(first.getValue());
        me().andExpect(status().isOk());
        refresh(cookie).andExpect(status().isOk());
    }

    @Test
    void twoTabsMayRefreshAtTheSameTime() throws Exception {
        refresh(cookie).andExpect(status().isOk());
        refresh(cookie).andExpect(status().isOk());
    }

    @Test
    void reusingAnOldTokenEndsTheWholeSession() throws Exception {
        Cookie stolen = cookie;
        adopt(refresh(stolen).andReturn());
        jdbc.update("update refresh_tokens set used_at = now() - interval '1 minute' where used_at is not null");

        refresh(stolen).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error").value("SESSION_EXPIRED"));
        refresh(cookie).andExpect(status().isUnauthorized());
    }

    @Test
    void missingUnknownAndExpiredTokensAreRejected() throws Exception {
        mvc.perform(post(AUTH + "refresh")).andExpect(status().isUnauthorized());
        refresh(new Cookie(RefreshCookie.NAME, "made-up")).andExpect(status().isUnauthorized());
        jdbc.update("update refresh_tokens set expires_at = now() - interval '1 second' "
                + "where user_id = (select id from users where email = ?)", email);
        refresh(cookie).andExpect(status().isUnauthorized());
    }

    @Test
    void logoutEndsBothTokens() throws Exception {
        mvc.perform(post(AUTH + "logout").header("Authorization", bearer).cookie(cookie))
                .andExpect(status().isNoContent()).andExpect(cookie().maxAge(RefreshCookie.NAME, 0));

        me().andExpect(status().isUnauthorized());
        refresh(cookie).andExpect(status().isUnauthorized());
    }

    @Test
    void changingThePasswordNeedsTheCurrentOneAndEndsAllSessions() throws Exception {
        changePassword("not-my-password").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("CURRENT_PASSWORD_INCORRECT"));
        me().andExpect(status().isOk());

        changePassword(PASSWORD).andExpect(status().isNoContent());

        me().andExpect(status().isUnauthorized());
        refresh(cookie).andExpect(status().isUnauthorized());
        mvc.perform(post(AUTH + "login").contentType(MediaType.APPLICATION_JSON)
                .content(credentials(email, "brand-new-password"))).andExpect(status().isOk());
    }

    @Test
    void changingThePasswordNeedsASession() throws Exception {
        bearer = "Bearer nope";
        changePassword(PASSWORD).andExpect(status().isUnauthorized());
    }

    @Test
    void repeatedLoginFailuresAreLimited() throws Exception {
        for (int i = 0; i < 10; i++) {
            mvc.perform(post(AUTH + "login").contentType(MediaType.APPLICATION_JSON)
                    .content(credentials(email, "wrong-password"))).andExpect(status().isUnauthorized());
        }
        mvc.perform(post(AUTH + "login").contentType(MediaType.APPLICATION_JSON)
                        .content(credentials(email, PASSWORD)))
                .andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.error").value("RATE_LIMITED"));
    }
}
