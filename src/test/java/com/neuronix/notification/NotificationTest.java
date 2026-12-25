package com.neuronix.notification;

import com.jayway.jsonpath.JsonPath;
import com.neuronix.support.IntegrationTest;
import com.neuronix.support.Pdfs;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class NotificationTest extends IntegrationTest {

    private static final String URL = "/api/v1/notifications";

    @Autowired
    private NotificationStreams streams;
    @Autowired
    private JdbcTemplate jdbc;
    private long userId;

    @BeforeEach
    void signIn() throws Exception {
        String email = uniqueEmail();
        bearer = registerAndGetBearer(email);
        userId = jdbc.queryForObject("select id from users where email = ?", Long.class, email);
    }

    private ResultActions call(HttpMethod method, String path) throws Exception {
        return mvc.perform(request(method, path).header("Authorization", bearer));
    }

    private ResultActions setPreferences(String json) throws Exception {
        return mvc.perform(put(URL + "/preferences").header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private MvcResult openStream() throws Exception {
        MvcResult stream = call(HttpMethod.GET, URL + "/stream").andExpect(status().isOk()).andReturn();
        await().until(() -> stream.getResponse().getContentAsString().contains("event:connected"));
        return stream;
    }

    private long ready(String name) throws Exception {
        long id = uploadPdf(name, Pdfs.withPages("Text of " + name));
        awaitStatus(id, "READY");
        return id;
    }

    @Test
    void aFinishedDocumentArrivesOnTheOpenStreamAndInTheList() throws Exception {
        MvcResult stream = openStream();
        long id = ready("report.pdf");

        await().untilAsserted(() -> assertThat(stream.getResponse().getContentAsString())
                .contains("event:notification", "\"type\":\"DOCUMENT_READY\"", "\"subjectName\":\"report.pdf\""));
        call(HttpMethod.GET, URL)
                .andExpect(jsonPath("$[0].type").value("DOCUMENT_READY"))
                .andExpect(jsonPath("$[0].subjectId").value(id))
                .andExpect(jsonPath("$[0].read").value(false));
    }

    @Test
    void nobodyElseIsNotified() throws Exception {
        MvcResult stream = openStream();
        bearer = registerAndGetBearer(uniqueEmail());
        ready("private.pdf");
        call(HttpMethod.GET, URL).andExpect(jsonPath("$", hasSize(1)));

        Thread.sleep(300);
        assertThat(stream.getResponse().getContentAsString()).doesNotContain("event:notification");
    }

    @Test
    void failuresAreNotifiedToo() throws Exception {
        awaitStatus(uploadPdf("scan.pdf", Pdfs.withPages("")), "FAILED");

        call(HttpMethod.GET, URL).andExpect(jsonPath("$[0].type").value("DOCUMENT_FAILED"));
    }

    @Test
    void readingLeavesNewerOnesUnread() throws Exception {
        ready("one.pdf");
        String body = call(HttpMethod.GET, URL).andReturn().getResponse().getContentAsString();
        long first = JsonPath.<Integer>read(body, "$[0].id");
        ready("two.pdf");

        call(HttpMethod.POST, URL + "/read?upToId=" + first).andExpect(status().isNoContent());

        call(HttpMethod.GET, URL + "/unread-count").andExpect(jsonPath("$.unread").value(1));
        call(HttpMethod.GET, URL + "?size=1").andExpect(jsonPath("$[0].read").value(false))
                .andExpect(header().string("X-Has-More", "true"));
        call(HttpMethod.GET, URL + "?size=1&page=1").andExpect(jsonPath("$[0].read").value(true))
                .andExpect(header().string("X-Has-More", "false"));
    }

    @Test
    void mutedTypesAreNotSaved() throws Exception {
        call(HttpMethod.GET, URL + "/preferences").andExpect(jsonPath("$.DOCUMENT_READY").value(true));
        setPreferences("{\"DOCUMENT_READY\":false}").andExpect(status().isOk())
                .andExpect(jsonPath("$.DOCUMENT_READY").value(false))
                .andExpect(jsonPath("$.DOCUMENT_FAILED").value(true));
        ready("quiet.pdf");
        call(HttpMethod.GET, URL).andExpect(jsonPath("$", hasSize(0)));

        setPreferences("{\"DOCUMENT_READY\":true}").andExpect(jsonPath("$.DOCUMENT_READY").value(true));
        setPreferences("{\"NOPE\":true}").andExpect(status().isBadRequest());
        setPreferences("{\"DOCUMENT_READY\":null}").andExpect(status().isBadRequest());
    }

    @Test
    void theOldestOfTooManyStreamsIsClosed() throws Exception {
        for (int i = 0; i < 7; i++) {
            openStream();
        }
        assertThat(streams.count(userId)).isEqualTo(5);
    }

    @Test
    void signingInIsRequired() throws Exception {
        mvc.perform(get(URL + "/stream")).andExpect(status().isUnauthorized());
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
    }
}
