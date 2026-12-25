package com.neuronix.config;

import com.neuronix.support.IntegrationTest;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;

class CorrelationIdTest extends IntegrationTest {

    private static final String UUID_PATTERN = "[0-9a-f-]{36}";

    @Test
    void keepsASafeIdAndReplacesEverythingElse() throws Exception {
        mvc.perform(get("/actuator/health").header(CorrelationIdFilter.HEADER, "abc-1"))
                .andExpect(header().string(CorrelationIdFilter.HEADER, "abc-1"));
        mvc.perform(get("/actuator/health"))
                .andExpect(header().string(CorrelationIdFilter.HEADER, matchesPattern(UUID_PATTERN)));
        mvc.perform(get("/api/v1/users/me").header(CorrelationIdFilter.HEADER, "x\nfake log line"))
                .andExpect(header().string(CorrelationIdFilter.HEADER, matchesPattern(UUID_PATTERN)));
    }
}
