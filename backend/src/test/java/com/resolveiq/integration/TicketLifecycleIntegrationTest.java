package com.resolveiq.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.resolveiq.enums.RoleName;
import com.resolveiq.repository.DepartmentRepository;
import com.resolveiq.repository.RoleRepository;
import com.resolveiq.repository.UserRepository;
import com.resolveiq.security.AuthenticatedUser;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/** The main story over HTTP: report, analyse, accept, assign, ask, answer, resolve, reopen. */
@IntegrationTest
class TicketLifecycleIntegrationTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;
    @Autowired
    UserRepository users;
    @Autowired
    RoleRepository roles;
    @Autowired
    DepartmentRepository departments;
    @Autowired
    PasswordEncoder encoder;

    private AuthenticatedUser engineer;
    private String employeeToken;
    private String engineerToken;

    @BeforeEach
    void signIn() throws Exception {
        Fixtures fixtures = new Fixtures(users, roles, departments, encoder);
        engineer = fixtures.create(RoleName.SUPPORT_ENGINEER);
        employeeToken = login(fixtures.create(RoleName.EMPLOYEE));
        engineerToken = login(engineer);
    }

    private String login(AuthenticatedUser user) throws Exception {
        String body = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(user.email(), Fixtures.PASSWORD)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(body).at("/data/accessToken").asText();
    }

    private JsonNode call(MockHttpServletRequestBuilder request, String token, String body, int expected) throws Exception {
        request.header("Authorization", "Bearer " + token);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        String response = mvc.perform(request).andExpect(status().is(expected)).andReturn().getResponse().getContentAsString();
        return json.readTree(response).path("data");
    }

    private String createTicket() throws Exception {
        return call(post("/api/v1/tickets"), employeeToken,
                "{\"title\":\"VPN drops at home\",\"description\":\"The VPN disconnects every few minutes\"}", 201).at("/ticket/id").asText();
    }

    private JsonNode awaitRecommendation(String ticket, String type) throws Exception {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(15));
        while (Instant.now().isBefore(deadline)) {
            for (JsonNode r : call(get("/api/v1/tickets/" + ticket + "/recommendations"), engineerToken, null, 200)) {
                if (r.path("type").asText().equals(type) && r.path("status").asText().equals("COMPLETED")) {
                    return r;
                }
            }
            Thread.sleep(100);
        }
        throw new AssertionError("No completed " + type + " recommendation");
    }

    @Test
    void fromReportToReopening() throws Exception {
        String id = createTicket();
        String base = "/api/v1/tickets/" + id;

        JsonNode triage = awaitRecommendation(id, "TRIAGE");
        assertThat(triage.path("priority").asText()).isEqualTo("HIGH");
        assertThat(call(get(base), engineerToken, null, 200).at("/ticket/priority").asText())
                .as("AI output must not change the ticket by itself").isEqualTo("MEDIUM");

        call(post("/api/v1/recommendations/" + triage.path("id").asText() + "/decision"), engineerToken, "{\"decision\":\"ACCEPTED\"}", 200);
        JsonNode accepted = call(get(base), engineerToken, null, 200);
        assertThat(accepted.at("/ticket/priority").asText()).isEqualTo("HIGH");
        assertThat(accepted.at("/ticket/status").asText()).isEqualTo("TRIAGED");

        call(put(base + "/assignee"), engineerToken, "{\"assigneeId\":\"%s\"}".formatted(engineer.id()), 200);
        call(put(base + "/status"), engineerToken, "{\"status\":\"IN_PROGRESS\"}", 200);
        call(post(base + "/comments"), engineerToken, "{\"body\":\"Old client again\",\"internal\":true}", 201);
        call(put(base + "/status"), engineerToken, "{\"status\":\"WAITING_FOR_USER\"}", 200);

        assertThat(call(get(base + "/comments"), employeeToken, null, 200)).as("internal note is hidden").isEmpty();
        call(post(base + "/comments"), employeeToken, "{\"body\":\"It is version 5.9\"}", 201);
        assertThat(call(get(base), employeeToken, null, 200).at("/ticket/status").asText()).isEqualTo("IN_PROGRESS");

        call(put(base + "/status"), engineerToken, "{\"status\":\"CLOSED\"}", 409);
        call(put(base + "/status"), engineerToken, "{\"status\":\"RESOLVED\"}", 409);
        call(put(base + "/status"), engineerToken, "{\"status\":\"RESOLVED\",\"resolutionNotes\":\"Updated to 6.2\"}", 200);
        call(put(base + "/status"), employeeToken, "{\"status\":\"REOPENED\"}", 200);

        assertThat(call(get(base + "/history"), engineerToken, null, 200).size()).isGreaterThan(8);
    }

    @Test
    void employeesSeeOnlyTheirOwnTickets() throws Exception {
        String id = createTicket();
        String stranger = login(new Fixtures(users, roles, departments, encoder).create(RoleName.EMPLOYEE));
        for (String path : new String[] {"", "/comments", "/history", "/attachments", "/duplicates"}) {
            call(get("/api/v1/tickets/" + id + path), stranger, null, 404);
        }
        call(get("/api/v1/tickets/" + id + "/recommendations"), employeeToken, null, 403);
        mvc.perform(get("/api/v1/tickets?scope=ALL&size=100").header("Authorization", "Bearer " + stranger))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.items[*].id", not(hasItem(id))));
    }

    @Test
    void similarTicketsOfColleaguesAreShownWithoutTheirContent() throws Exception {
        createTicket();
        String stranger = login(new Fixtures(users, roles, departments, encoder).create(RoleName.EMPLOYEE));
        Instant deadline = Instant.now().plus(Duration.ofSeconds(15));
        JsonNode candidates;
        do {
            Thread.sleep(100);
            candidates = call(post("/api/v1/tickets/duplicates/check"), stranger,
                    "{\"title\":\"VPN drops at home\",\"description\":\"VPN disconnects every few minutes\"}", 200).path("candidates");
        } while (candidates.isEmpty() && Instant.now().isBefore(deadline));
        assertThat(candidates).isNotEmpty().hasSizeLessThanOrEqualTo(5);
        assertThat(candidates.get(0).path("reference").asText()).startsWith("INC-");
        assertThat(candidates.get(0).path("title").isNull()).isTrue();
        assertThat(candidates.get(0).path("ticketId").isNull()).isTrue();
    }

    @Test
    void attachmentsAreCheckedAndProtected() throws Exception {
        String url = "/api/v1/tickets/" + createTicket() + "/attachments";
        mvc.perform(MockMvcRequestBuilders.multipart(url).file(new MockMultipartFile("file", "run.exe", "image/png", new byte[] {1}))
                .header("Authorization", "Bearer " + employeeToken)).andExpect(status().isBadRequest());
        String body = mvc.perform(MockMvcRequestBuilders.multipart(url)
                        .file(new MockMultipartFile("file", "../../client.log", null, "log line".getBytes()))
                        .header("Authorization", "Bearer " + employeeToken))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        JsonNode saved = json.readTree(body).path("data");
        assertThat(saved.path("fileName").asText()).isEqualTo("client.log");
        String content = mvc.perform(get(url + "/" + saved.path("id").asText()).header("Authorization", "Bearer " + engineerToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(content).isEqualTo("log line");
    }

    @Test
    void refreshRotatesTheSession() throws Exception {
        AuthenticatedUser user = new Fixtures(users, roles, departments, encoder).create(RoleName.EMPLOYEE);
        Cookie first = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(user.email(), Fixtures.PASSWORD)))
                .andReturn().getResponse().getCookie("resolveiq_refresh");
        Cookie second = mvc.perform(post("/api/v1/auth/refresh").cookie(first)).andExpect(status().isOk())
                .andReturn().getResponse().getCookie("resolveiq_refresh");
        assertThat(second.getValue()).isNotEqualTo(first.getValue());
        mvc.perform(post("/api/v1/auth/logout").cookie(second)).andExpect(status().isOk());
        mvc.perform(post("/api/v1/auth/refresh").cookie(second)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/auth/refresh").cookie(first)).andExpect(status().isUnauthorized());
    }
}
