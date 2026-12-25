package com.neuronix.support;

import com.jayway.jsonpath.JsonPath;
import com.neuronix.ai.LlmClient;
import com.neuronix.mail.EmailSender;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.time.Duration;
import java.util.UUID;

import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Runs the whole application against a real Postgres with pgvector. OpenAI, S3 and email are replaced, so no test
 * calls a paid or external service. All subclasses share one container and one application context.
 */
@SpringBootTest(properties = "app.internal.token=" + IntegrationTest.INTERNAL_TOKEN)
@AutoConfigureMockMvc
@Import(TestDoubles.class)
@ActiveProfiles({"test", "dev"})
public abstract class IntegrationTest {

    protected static final String PASSWORD = "correct-horse-1";
    protected static final String INTERNAL_TOKEN = "test-internal-token-0123456789abcdef";

    @ServiceConnection
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(
            DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres"))
            .withInitScript("init-pgvector.sql");

    static {
        POSTGRES.start();
    }

    @Autowired
    protected MockMvc mvc;
    @MockitoBean
    protected LlmClient llmClient;
    @Autowired
    protected FakeEmbeddingModel embeddingModel;
    @Autowired
    protected InMemoryStorage storage;
    @Autowired
    protected FakeAgents agents;
    @MockitoBean
    protected EmailSender emailSender;

    /** The signed-in user of the test, for the document helpers below. */
    protected String bearer;

    protected static String uniqueEmail() {
        return "user-" + UUID.randomUUID() + "@example.com";
    }

    protected static String credentials(String email, String password) {
        return "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password);
    }

    /** Registers a user and returns the Authorization header value. */
    protected String registerAndGetBearer(String email) throws Exception {
        String body = mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON).content(credentials(email, PASSWORD)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.<String>read(body, "$.accessToken");
    }

    protected long uploadPdf(String name, byte[] content) throws Exception {
        String body = mvc.perform(multipart("/api/v1/documents")
                        .file(new MockMultipartFile("file", name, "application/pdf", content))
                        .header("Authorization", bearer))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.<Integer>read(body, "$.id");
    }

    protected void awaitStatus(long documentId, String expected) {
        await().atMost(Duration.ofSeconds(15)).pollInterval(Duration.ofMillis(100)).untilAsserted(() ->
                mvc.perform(get("/api/v1/documents/{id}", documentId).header("Authorization", bearer))
                        .andExpect(jsonPath("$.status").value(expected)));
    }
}
