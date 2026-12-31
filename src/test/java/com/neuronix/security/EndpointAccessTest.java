package com.neuronix.security;

import com.jayway.jsonpath.JsonPath;
import com.neuronix.support.IntegrationTest;
import com.neuronix.support.Pdfs;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Asks the application for all its endpoints, so a new one that is not protected fails here. */
class EndpointAccessTest extends IntegrationTest {

    /** Everything that works without an access token. Think twice before you add something. */
    private static final Set<String> PUBLIC = Set.of(
            "/api/v1/auth/login", "/api/v1/auth/register", "/api/v1/auth/verify-email-otp", "/api/v1/auth/refresh",
            "/api/v1/auth/resend-otp", "/api/v1/auth/forgot-password/request",
            "/api/v1/auth/forgot-password/verify-otp", "/api/v1/auth/forgot-password/reset", "/api/v1/auth/logout",
            "/error");

    private record Endpoint(HttpMethod method, String path) {
    }

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping mapping;
    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void signIn() throws Exception {
        when(llmClient.generateResponse(any())).thenReturn("Answer");
        bearer = registerAndGetBearer(uniqueEmail());
    }

    private List<Endpoint> endpoints() {
        List<Endpoint> endpoints = new ArrayList<>();
        mapping.getHandlerMethods().keySet().forEach(info -> info.getPatternValues().forEach(path -> {
            if (info.getMethodsCondition().getMethods().isEmpty()) {
                endpoints.add(new Endpoint(HttpMethod.GET, path));
            }
            info.getMethodsCondition().getMethods().forEach(m -> endpoints.add(new Endpoint(m.asHttpMethod(), path)));
        }));
        return endpoints;
    }

    private int call(Endpoint endpoint, String path, String authorization) throws Exception {
        var request = request(endpoint.method(), path)
                .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"Stolen\",\"name\":\"Stolen\"}");
        if (authorization != null) {
            request.header("Authorization", authorization);
        }
        return mvc.perform(request).andReturn().getResponse().getStatus();
    }

    private long idFrom(String body, String field) {
        return JsonPath.<Integer>read(body, "$." + field);
    }

    private String send(String path, String json) throws Exception {
        return mvc.perform(post(path).header("Authorization", bearer)
                        .contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().is2xxSuccessful()).andReturn().getResponse().getContentAsString();
    }

    @Test
    void everyEndpointNeedsAnAccessTokenUnlessListedAsPublic() throws Exception {
        List<String> open = new ArrayList<>();
        int checked = 0;
        for (Endpoint endpoint : endpoints()) {
            if (!PUBLIC.contains(endpoint.path())) {
                checked++;
                int status = call(endpoint, endpoint.path().replaceAll("\\{[^}]+}", "1"), null);
                if (status != 401) {
                    open.add(endpoint + " answered " + status);
                }
            }
        }
        assertThat(checked).isGreaterThan(25);
        assertThat(open).isEmpty();
    }

    @Test
    void everythingWithAnIdLooksMissingToOtherUsers() throws Exception {
        long document = uploadPdf("private.pdf", Pdfs.withPages("Private text"));
        awaitStatus(document, "READY");
        String answer = send("/api/v1/chat", "{\"message\":\"Private\"}");
        Map<String, Long> ids = Map.of(
                "documentId", document,
                "conversationId", idFrom(answer, "conversationId"),
                "messageId", idFrom(answer, "message.id"),
                "id", idFrom(send("/api/v1/knowledge-bases", "{\"name\":\"Private\"}"), "id"));
        String owner = bearer;
        String stranger = registerAndGetBearer(uniqueEmail());

        List<String> leaks = new ArrayList<>();
        int checked = 0;
        for (Endpoint endpoint : endpoints()) {
            if (!endpoint.path().contains("{")) {
                continue;
            }
            String path = endpoint.path();
            for (var id : ids.entrySet()) {
                path = path.replace("{" + id.getKey() + "}", id.getValue().toString());
            }
            assertThat(path).as("Add an id of the owner for this new endpoint").doesNotContain("{");
            checked++;
            int status = call(endpoint, path, stranger);
            if (status != 404) {
                leaks.add(endpoint + " answered " + status);
            }
        }
        assertThat(checked).isGreaterThan(12);
        assertThat(leaks).isEmpty();

        // Nothing was changed or deleted, and the ids were right: the owner still gets everything.
        for (String path : List.of("/api/v1/documents/" + document, "/api/v1/knowledge-bases/" + ids.get("id"),
                "/api/v1/conversations/" + ids.get("conversationId") + "/messages/" + ids.get("messageId"))) {
            String body = mvc.perform(get(path).header("Authorization", owner))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            assertThat(body).doesNotContain("Stolen");
        }
    }

    /** Every list and overview, also ones that are added later: nothing of the owner appears for somebody else. */
    @Test
    void listsShowOnlyYourOwnThings() throws Exception {
        String mark = "mark" + UUID.randomUUID().toString().replace("-", "");
        long document = uploadPdf(mark + ".pdf", Pdfs.withPages("Private text"));
        awaitStatus(document, "READY");
        send("/api/v1/chat", "{\"message\":\"%s\"}".formatted(mark));
        send("/api/v1/knowledge-bases", "{\"name\":\"%s\"}".formatted(mark));
        String owner = bearer;
        String stranger = registerAndGetBearer(uniqueEmail());

        int showsTheMark = 0;
        List<String> leaks = new ArrayList<>();
        for (Endpoint endpoint : endpoints()) {
            if (endpoint.method() != HttpMethod.GET || endpoint.path().contains("{")
                    || PUBLIC.contains(endpoint.path()) || endpoint.path().endsWith("/stream")) {
                continue;
            }
            showsTheMark += read(endpoint.path(), owner).contains(mark) ? 1 : 0;
            if (read(endpoint.path(), stranger).contains(mark)) {
                leaks.add(endpoint.path());
            }
        }
        // Chats, documents and knowledge bases at least. Otherwise this test would prove nothing.
        assertThat(showsTheMark).isGreaterThanOrEqualTo(3);
        assertThat(leaks).isEmpty();
        assertThat(read("/api/v1/usage", owner)).doesNotContain("\"tokensUsed\":0,");
        assertThat(read("/api/v1/usage", stranger)).contains("\"tokensUsed\":0,");
    }

    private String read(String path, String authorization) throws Exception {
        return mvc.perform(get(path).header("Authorization", authorization))
                .andReturn().getResponse().getContentAsString();
    }

    @Test
    void passwordsAreStoredOnlyAsBcryptHashes() throws Exception {
        String email = uniqueEmail();
        registerAndGetBearer(email);
        assertThat(jdbc.queryForObject("select password_hash from users where email = ?", String.class, email))
                .startsWith("$2").hasSize(60).doesNotContain(PASSWORD);
    }

    /** CVE-2026-142242: jjwt unpacks encrypted tokens without a size limit. Ours are signed, so it must never start. */
    @Test
    void encryptedAndUnsignedTokensAreRejected() throws Exception {
        String encrypted = Jwts.builder().subject("someone@example.com").claim("fill", "0".repeat(100_000))
                .compressWith(Jwts.ZIP.GZIP)
                .encryptWith(Jwts.ENC.A256GCM.key().build(), Jwts.ENC.A256GCM).compact();
        String unsigned = Jwts.builder().subject("someone@example.com").claim("ver", 0).compact();
        for (String token : List.of(encrypted, unsigned)) {
            mvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + token))
                    .andExpect(status().isUnauthorized());
        }
    }
}
