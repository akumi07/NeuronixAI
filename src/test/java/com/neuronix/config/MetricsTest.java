package com.neuronix.config;

import com.neuronix.support.IntegrationTest;
import com.neuronix.support.Pdfs;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMetrics
@TestPropertySource(properties = "app.metrics.token=" + MetricsTest.TOKEN)
class MetricsTest extends IntegrationTest {

    static final String TOKEN = "only-for-prometheus";

    private String metrics() throws Exception {
        return mvc.perform(get("/actuator/prometheus").header("Authorization", "Bearer " + TOKEN))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    @Test
    void onlyTheMetricsTokenOpensThem() throws Exception {
        bearer = registerAndGetBearer(uniqueEmail());
        mvc.perform(get("/actuator/prometheus")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/prometheus").header("Authorization", bearer)).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/prometheus").header(InternalApiProperties.HEADER, INTERNAL_TOKEN))
                .andExpect(status().isUnauthorized());
        assertThat(metrics()).contains("jvm_memory_used_bytes");
    }

    @Test
    void countsAnswersDocumentsAndJobs() throws Exception {
        bearer = registerAndGetBearer(uniqueEmail());
        awaitStatus(uploadPdf("a.pdf", Pdfs.withPages("Some text")), "READY");
        when(llmClient.generateResponse(any())).thenReturn("Answer");
        mvc.perform(post("/api/v1/chat").header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"Hi\"}")).andExpect(status().isOk());

        assertThat(metrics())
                .containsPattern("neuronix_chat_turns_seconds_count\\{.*outcome=\"completed\"")
                .containsPattern("neuronix_documents_processing_seconds_count\\{.*result=\"ready\"")
                .containsPattern("neuronix_jobs_total\\{result=\"finished\",type=\"PROCESS_DOCUMENT\"")
                .contains("neuronix_chat_running 0.0", "neuronix_notifications_connections");
    }

    @Test
    void probesAreOpenAndShowNoDetails() throws Exception {
        for (String path : new String[]{"/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness"}) {
            String body = mvc.perform(get(path)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            assertThat(body).contains("UP").doesNotContain("database", "PostgreSQL");
        }
    }
}
