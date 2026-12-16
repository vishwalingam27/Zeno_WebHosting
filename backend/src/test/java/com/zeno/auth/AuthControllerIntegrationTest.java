package com.zeno.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zeno.config.JwtProperties;
import com.zeno.entity.User;
import com.zeno.entity.UserRole;
import com.zeno.repository.DeploymentRepository;
import com.zeno.repository.UserRepository;
import com.zeno.repository.WebsiteRepository;
import com.zeno.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthControllerIntegrationTest {

    private static final String PASSWORD = "Str0ng!Pass1";
    private static final String NEW_PASSWORD = "N3w!Password2";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private WebsiteRepository websiteRepository;

    @Autowired
    private DeploymentRepository deploymentRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @BeforeEach
    void cleanDatabase() {
        // Websites/deployments may be left behind by other test classes sharing the
        // in-memory database; foreign keys are RESTRICT so remove them first.
        deploymentRepository.deleteAllInBatch();
        websiteRepository.deleteAllInBatch();
        userRepository.deleteAll();
    }

    // ---------------------------------------------------------------- helpers

    private String json(Map<String, Object> body) throws Exception {
        return objectMapper.writeValueAsString(body);
    }

    private ResultActions registerRequest(String fullName, String username, String email, String password)
            throws Exception {
        return mockMvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                        "fullName", fullName,
                        "username", username,
                        "email", email,
                        "password", password))));
    }

    private JsonNode bodyOf(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private String registerAndGetToken(String username, String email, String password) throws Exception {
        MvcResult result = registerRequest("Jane Doe", username, email, password)
                .andExpect(status().isCreated())
                .andReturn();
        return bodyOf(result).path("data").path("accessToken").asText();
    }

    private String loginAndGetToken(String identifier, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "identifier", identifier, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        return bodyOf(result).path("data").path("accessToken").asText();
    }

    private ResultActions getMe(String token) throws Exception {
        return mockMvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    // ------------------------------------------------------------ registration

    @Test
    void registerCreatesHashedAccountAndReturnsSignedToken() throws Exception {
        MvcResult result = registerRequest("Jane Doe", "Jane_Doe", "Jane@Example.com", PASSWORD)
                .andExpect(status().isCreated())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.data.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.data.expiresAt").isNotEmpty())
                .andExpect(jsonPath("$.data.user.username").value("jane_doe"))
                .andExpect(jsonPath("$.data.user.email").value("jane@example.com"))
                .andExpect(jsonPath("$.data.user.fullName").value("Jane Doe"))
                .andExpect(jsonPath("$.data.user.role").value("USER"))
                .andExpect(jsonPath("$.data.user.password").doesNotExist())
                .andExpect(jsonPath("$.timestamp").isNotEmpty())
                .andReturn();

        String rawResponse = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(rawResponse).doesNotContain(PASSWORD);
        String token = bodyOf(result).path("data").path("accessToken").asText();

        User saved = userRepository.findByUsername("jane_doe").orElseThrow();
        assertThat(saved.getEmail()).isEqualTo("jane@example.com");
        assertThat(saved.getRole()).isEqualTo(UserRole.USER);
        assertThat(saved.getPassword()).isNotEqualTo(PASSWORD);
        assertThat(saved.getPassword()).startsWith("$2");
        assertThat(passwordEncoder.matches(PASSWORD, saved.getPassword())).isTrue();
        assertThat(rawResponse).doesNotContain(saved.getPassword());
        assertThat(saved.getTokenVersion()).isZero();

        JwtService.ParsedToken parsed = jwtService.parseToken(token);
        assertThat(parsed.userId()).isEqualTo(saved.getId());
        assertThat(parsed.username()).isEqualTo("jane_doe");
        assertThat(parsed.role()).isEqualTo("USER");
        assertThat(parsed.tokenVersion()).isZero();
    }

    @Test
    void registerRejectsDuplicateUsernameAndEmailCaseInsensitively() throws Exception {
        registerAndGetToken("jane_doe", "jane@example.com", PASSWORD);

        registerRequest("Other Person", "JANE_DOE", "other@example.com", PASSWORD)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("USERNAME_TAKEN"))
                .andExpect(jsonPath("$.fieldErrors.username").isNotEmpty())
                .andExpect(jsonPath("$.path").value("/api/auth/register"));

        registerRequest("Other Person", "other_user", "JANE@example.com", PASSWORD)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_TAKEN"))
                .andExpect(jsonPath("$.fieldErrors.email").isNotEmpty());

        assertThat(userRepository.count()).isEqualTo(1);
    }

    @Test
    void registerReturnsFieldErrorsForInvalidInput() throws Exception {
        registerRequest("J", "1bad name!", "not-an-email", "weak")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors.fullName").isNotEmpty())
                .andExpect(jsonPath("$.fieldErrors.username").isNotEmpty())
                .andExpect(jsonPath("$.fieldErrors.email").isNotEmpty())
                .andExpect(jsonPath("$.fieldErrors.password").isNotEmpty())
                .andExpect(jsonPath("$.path").value("/api/auth/register"));

        assertThat(userRepository.count()).isZero();
    }

    @Test
    void malformedJsonReturnsSafeBadRequest() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{not valid json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BAD_REQUEST"))
                .andExpect(jsonPath("$.message").value("Malformed request body."))
                .andReturn();

        String raw = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(raw).doesNotContain("Exception", "jackson", "com.zeno");
    }

    // ------------------------------------------------------------------- login

    @Test
    void loginAcceptsUsernameOrEmailCaseInsensitively() throws Exception {
        registerAndGetToken("jane_doe", "jane@example.com", PASSWORD);

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("identifier", "  JANE_DOE ", "password", PASSWORD))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.data.user.username").value("jane_doe"));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("identifier", "Jane@Example.COM", "password", PASSWORD))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.user.username").value("jane_doe"));

        String firstToken = loginAndGetToken("jane_doe", PASSWORD);
        String secondToken = loginAndGetToken("jane_doe", PASSWORD);
        assertThat(jwtService.parseToken(firstToken).jti()).isNotEqualTo(jwtService.parseToken(secondToken).jti());
    }

    @Test
    void loginFailureIsGenericForWrongPasswordAndUnknownAccount() throws Exception {
        registerAndGetToken("jane_doe", "jane@example.com", PASSWORD);

        MvcResult wrongPassword = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("identifier", "jane_doe", "password", "Wr0ng!Pass9"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
                .andReturn();

        MvcResult unknownUser = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("identifier", "nobody@example.com", "password", PASSWORD))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"))
                .andReturn();

        JsonNode wrongBody = bodyOf(wrongPassword);
        JsonNode unknownBody = bodyOf(unknownUser);
        assertThat(wrongBody.path("message").asText()).isEqualTo("Invalid email/username or password.");
        assertThat(unknownBody.path("message").asText()).isEqualTo(wrongBody.path("message").asText());
        assertThat(wrongBody.has("fieldErrors")).isFalse();
    }

    @Test
    void loginValidatesBlankFields() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("identifier", " ", "password", ""))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors.identifier").isNotEmpty())
                .andExpect(jsonPath("$.fieldErrors.password").isNotEmpty());
    }

    // ----------------------------------------------------------- token & access

    @Test
    void protectedEndpointsRejectMissingInvalidAndForeignTokens() throws Exception {
        registerAndGetToken("jane_doe", "jane@example.com", PASSWORD);

        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.path").value("/api/auth/me"))
                .andExpect(jsonPath("$.timestamp").isNotEmpty());

        mockMvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        // A structurally valid token signed with a different key must be rejected.
        JwtService attackerService = new JwtService(
                new JwtProperties("attacker-controlled-secret-0123456789abcdef", "zeno", 30));
        User jane = userRepository.findByUsername("jane_doe").orElseThrow();
        String forgedToken = attackerService.issueToken(jane).token();

        getMe(forgedToken)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void meReturnsFreshProfileForValidToken() throws Exception {
        String token = registerAndGetToken("jane_doe", "jane@example.com", PASSWORD);

        getMe(token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.username").value("jane_doe"))
                .andExpect(jsonPath("$.data.email").value("jane@example.com"))
                .andExpect(jsonPath("$.data.fullName").value("Jane Doe"))
                .andExpect(jsonPath("$.data.password").doesNotExist());

        // Profile changes made server-side are reflected immediately; the token is
        // only an identity reference, never a cached copy of the profile.
        User jane = userRepository.findByUsername("jane_doe").orElseThrow();
        jane.setFullName("Jane Updated");
        userRepository.saveAndFlush(jane);

        getMe(token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fullName").value("Jane Updated"));
    }

    @Test
    void unknownApiPathReturnsNotFoundEnvelopeForAuthenticatedUser() throws Exception {
        String token = registerAndGetToken("jane_doe", "jane@example.com", PASSWORD);

        mockMvc.perform(get("/api/does-not-exist").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.path").value("/api/does-not-exist"));
    }

    // ------------------------------------------------------------------ logout

    @Test
    void logoutRevokesOnlyThePresentedToken() throws Exception {
        String firstToken = registerAndGetToken("jane_doe", "jane@example.com", PASSWORD);
        String secondToken = loginAndGetToken("jane_doe", PASSWORD);

        getMe(firstToken).andExpect(status().isOk());

        mockMvc.perform(post("/api/auth/logout").header(HttpHeaders.AUTHORIZATION, "Bearer " + firstToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        getMe(firstToken)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        getMe(secondToken).andExpect(status().isOk());

        // Replaying the revoked token, even to logout again, is rejected.
        mockMvc.perform(post("/api/auth/logout").header(HttpHeaders.AUTHORIZATION, "Bearer " + firstToken))
                .andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------- change password

    @Test
    void changePasswordChecksCurrentPasswordAndRejectsReuse() throws Exception {
        String token = registerAndGetToken("jane_doe", "jane@example.com", PASSWORD);

        mockMvc.perform(put("/api/auth/change-password")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("currentPassword", "Wr0ng!Pass9", "newPassword", NEW_PASSWORD))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_CURRENT_PASSWORD"))
                .andExpect(jsonPath("$.fieldErrors.currentPassword").isNotEmpty());

        mockMvc.perform(put("/api/auth/change-password")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("currentPassword", PASSWORD, "newPassword", PASSWORD))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PASSWORD_UNCHANGED"))
                .andExpect(jsonPath("$.fieldErrors.newPassword").isNotEmpty());

        mockMvc.perform(put("/api/auth/change-password")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("currentPassword", PASSWORD, "newPassword", "weak"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors.newPassword").isNotEmpty());

        // The password was not changed by any of the failed attempts.
        getMe(token).andExpect(status().isOk());
    }

    @Test
    void changePasswordInvalidatesAllExistingTokensAndRequiresNewPassword() throws Exception {
        String registrationToken = registerAndGetToken("jane_doe", "jane@example.com", PASSWORD);
        String loginToken = loginAndGetToken("jane_doe", PASSWORD);

        mockMvc.perform(put("/api/auth/change-password")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + loginToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("currentPassword", PASSWORD, "newPassword", NEW_PASSWORD))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        // Every token issued before the change is now rejected.
        getMe(registrationToken).andExpect(status().isUnauthorized());
        getMe(loginToken).andExpect(status().isUnauthorized());

        User saved = userRepository.findByUsername("jane_doe").orElseThrow();
        assertThat(saved.getTokenVersion()).isEqualTo(1);
        assertThat(passwordEncoder.matches(NEW_PASSWORD, saved.getPassword())).isTrue();
        assertThat(passwordEncoder.matches(PASSWORD, saved.getPassword())).isFalse();

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("identifier", "jane_doe", "password", PASSWORD))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));

        String freshToken = loginAndGetToken("jane@example.com", NEW_PASSWORD);
        getMe(freshToken).andExpect(status().isOk());
    }

    // -------------------------------------------------------------- admin RBAC

    @Test
    void adminEndpointRequiresAdminRole() throws Exception {
        String userToken = registerAndGetToken("regular_user", "regular@example.com", PASSWORD);
        registerAndGetToken("admin_user", "admin@example.com", PASSWORD);

        User admin = userRepository.findByUsername("admin_user").orElseThrow();
        admin.setRole(UserRole.ADMIN);
        userRepository.saveAndFlush(admin);
        String adminToken = loginAndGetToken("admin_user", PASSWORD);

        mockMvc.perform(get("/api/admin/users"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        mockMvc.perform(get("/api/admin/users").header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        mockMvc.perform(get("/api/admin/users").header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(2))
                .andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.page").value(0))
                .andExpect(jsonPath("$.data.size").value(20))
                .andExpect(jsonPath("$.data.first").value(true))
                .andExpect(jsonPath("$.data.last").value(true))
                .andExpect(jsonPath("$.data.content[0].username").value("regular_user"))
                .andExpect(jsonPath("$.data.content[0].password").doesNotExist());

        mockMvc.perform(get("/api/admin/users?page=1&size=1")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.content[0].username").value("admin_user"))
                .andExpect(jsonPath("$.data.page").value(1))
                .andExpect(jsonPath("$.data.totalPages").value(2))
                .andExpect(jsonPath("$.data.first").value(false))
                .andExpect(jsonPath("$.data.last").value(true));
    }

    // -------------------------------------------------------------------- CORS

    @Test
    void corsAllowsConfiguredOriginAndRejectsOthers() throws Exception {
        mockMvc.perform(options("/api/auth/login")
                        .header(HttpHeaders.ORIGIN, "http://localhost:5173")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "content-type,authorization"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:5173"))
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS));

        mockMvc.perform(options("/api/auth/login")
                        .header(HttpHeaders.ORIGIN, "http://evil.example")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));

        // Simple requests from a foreign origin are rejected before reaching controllers.
        mockMvc.perform(post("/api/auth/login")
                        .header(HttpHeaders.ORIGIN, "http://evil.example")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("identifier", "x", "password", "y"))))
                .andExpect(status().isForbidden());
    }
}
