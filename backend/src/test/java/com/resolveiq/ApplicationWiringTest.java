package com.resolveiq;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.resolveiq.dto.AuthDtos.AuthResponse;
import com.resolveiq.dto.PageResponse;
import com.resolveiq.entity.User;
import com.resolveiq.enums.RoleName;
import com.resolveiq.exception.AuthenticationFailedException;
import com.resolveiq.rag.KnowledgeDocumentService;
import com.resolveiq.security.JwtService;
import com.resolveiq.service.AnalyticsService;
import com.resolveiq.service.AuthService;
import com.resolveiq.service.DepartmentService;
import com.resolveiq.service.TicketService;
import com.resolveiq.service.UserService;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Starts the complete application without a database. Startup alone proves that all beans fit together
 * and that Hibernate accepts every mapping and JPQL query. The tests then check authentication, role
 * rules and error responses with real signed tokens against the real filter chain.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"test", "nodb"})
@Import(StubAiConfig.class)
class ApplicationWiringTest {

    @Autowired
    MockMvc mvc;
    @Autowired
    JwtService jwt;
    @MockitoBean
    TicketService ticketService;
    @MockitoBean
    UserService userService;
    @MockitoBean
    AuthService authService;
    @MockitoBean
    DepartmentService departmentService;
    @MockitoBean
    AnalyticsService analyticsService;
    @MockitoBean
    KnowledgeDocumentService documentService;

    private String bearer(RoleName role) {
        User user = TestData.user(UUID.randomUUID(), role);
        return "Bearer " + jwt.issue(user).value();
    }

    @Test
    void anonymousCallsAreRefusedInTheStandardEnvelope() throws Exception {
        mvc.perform(get("/api/v1/tickets")).andExpect(status().isUnauthorized())
                .andExpect(header().exists("X-Request-Id"))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));
        mvc.perform(get("/api/v1/tickets").header("Authorization", "Bearer forged.token.value"))
                .andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @CsvSource({
            "EMPLOYEE,/api/v1/users,403", "SUPPORT_ENGINEER,/api/v1/users,403", "ADMIN,/api/v1/users,200",
            "EMPLOYEE,/api/v1/users/engineers,403", "SUPPORT_ENGINEER,/api/v1/users/engineers,200",
            "EMPLOYEE,/api/v1/analytics/overview,403", "SUPPORT_ENGINEER,/api/v1/analytics/overview,403", "ADMIN,/api/v1/analytics/overview,200",
            "SUPPORT_ENGINEER,/api/v1/departments,403", "ADMIN,/api/v1/departments,200",
            "EMPLOYEE,/api/v1/ai/analyses,403", "EMPLOYEE,/api/v1/tickets/duplicates/pairs,403",
            "SUPPORT_ENGINEER,/api/v1/settings,403", "SUPPORT_ENGINEER,/api/v1/audit-logs,403",
            "EMPLOYEE,/api/v1/tickets,200", "EMPLOYEE,/api/v1/knowledge/documents,200",
            "SUPPORT_ENGINEER,/actuator/metrics,403"})
    void readAccessFollowsTheRole(RoleName role, String path, int expected) throws Exception {
        mvc.perform(get(path).header("Authorization", bearer(role))).andExpect(status().is(expected));
    }

    @Test
    void onlyAdministratorsChangeConfigurationAndKnowledge() throws Exception {
        UUID id = UUID.randomUUID();
        mvc.perform(delete("/api/v1/knowledge/documents/" + id).header("Authorization", bearer(RoleName.SUPPORT_ENGINEER)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
        mvc.perform(put("/api/v1/sla-policies/HIGH").header("Authorization", bearer(RoleName.SUPPORT_ENGINEER))
                .contentType(MediaType.APPLICATION_JSON).content("{\"responseMinutes\":1,\"resolutionMinutes\":2}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(documentService);
        mvc.perform(delete("/api/v1/knowledge/documents/" + id).header("Authorization", bearer(RoleName.ADMIN)))
                .andExpect(status().isOk());
    }

    @Test
    void invalidInputIsReportedPerField() throws Exception {
        mvc.perform(post("/api/v1/tickets").header("Authorization", bearer(RoleName.EMPLOYEE))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"Hi\",\"description\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.error.fieldErrors.title").exists())
                .andExpect(jsonPath("$.error.fieldErrors.description").exists());
        mvc.perform(post("/api/v1/tickets").header("Authorization", bearer(RoleName.EMPLOYEE))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"A valid title\",\"description\":\"A valid description\",\"priority\":\"MEGA\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("MALFORMED_REQUEST"));
        verifyNoInteractions(ticketService);
    }

    @Test
    void listParametersAreValidated() throws Exception {
        when(ticketService.search(any(), any(), any())).thenReturn(new PageResponse<>(List.of(), 0, 20, 0, 0));
        String token = bearer(RoleName.EMPLOYEE);
        mvc.perform(get("/api/v1/tickets?status=OPEN&status=CLOSED&scope=ALL&sort=priority,desc").header("Authorization", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.items").isArray());
        mvc.perform(get("/api/v1/tickets?size=5000").header("Authorization", token)).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/tickets?sort=passwordHash").header("Authorization", token)).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/tickets?status=NONSENSE").header("Authorization", token)).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/tickets/not-a-uuid").header("Authorization", token)).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/unknown").header("Authorization", token)).andExpect(status().isNotFound());
    }

    @Test
    void theRefreshTokenTravelsOnlyInAProtectedCookie() throws Exception {
        when(authService.login(any(), any())).thenReturn(new AuthService.Session(new AuthResponse("access", Instant.now(), null), "refresh-value"));
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"a@b.example\",\"password\":\"x\"}"))
                .andExpect(status().isOk())
                .andExpect(cookie().value("resolveiq_refresh", "refresh-value"))
                .andExpect(cookie().httpOnly("resolveiq_refresh", true))
                .andExpect(cookie().sameSite("resolveiq_refresh", "Strict"))
                .andExpect(jsonPath("$.data.refreshToken").doesNotExist());
    }

    @Test
    void aFailedLoginReturns401() throws Exception {
        when(authService.login(any(), any())).thenThrow(new AuthenticationFailedException("Email or password is incorrect"));
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"a@b.example\",\"password\":\"x\"}"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error.message").value("Email or password is incorrect"));
    }
}
