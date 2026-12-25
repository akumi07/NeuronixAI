package com.neuronix.support;

import com.jayway.jsonpath.JsonPath;
import com.neuronix.ai.LlmClient;
import com.neuronix.mail.EmailSender;
import com.neuronix.rag.embedding.EmbeddingService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import software.amazon.awssdk.services.s3.S3Client;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Runs the whole application against a real Postgres with pgvector. OpenAI and S3 are mocked, so no test
 * calls a paid or external service. All subclasses share one container and one application context.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"test", "dev"})
public abstract class IntegrationTest {

    protected static final String PASSWORD = "correct-horse-1";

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
    @MockitoBean
    protected EmbeddingService embeddingService;
    @MockitoBean
    protected S3Client s3Client;
    @MockitoBean
    protected EmailSender emailSender;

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
}
