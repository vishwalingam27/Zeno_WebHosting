package com.zeno.website;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zeno.entity.Deployment;
import com.zeno.entity.DeploymentStatus;
import com.zeno.entity.User;
import com.zeno.entity.Website;
import com.zeno.repository.DeploymentRepository;
import com.zeno.repository.UserRepository;
import com.zeno.repository.WebsiteRepository;
import com.zeno.storage.StorageService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class WebsiteControllerIntegrationTest {

    private static final String PASSWORD = "Str0ng!Pass1";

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
    private StorageService storageService;

    private String aliceToken;
    private String bobToken;
    private Long aliceId;
    private Long bobId;

    @BeforeEach
    void setUp() throws Exception {
        deploymentRepository.deleteAllInBatch();
        websiteRepository.deleteAllInBatch();
        userRepository.deleteAll();
        deleteStorageUser("alice");
        deleteStorageUser("bob");

        JsonNode alice = register("alice", "Alice Anderson", "alice@example.com");
        aliceToken = alice.path("accessToken").asText();
        aliceId = alice.path("user").path("id").asLong();
        JsonNode bob = register("bob", "Bob Brown", "bob@example.com");
        bobToken = bob.path("accessToken").asText();
        bobId = bob.path("user").path("id").asLong();
    }

    @AfterEach
    void tearDown() {
        deleteStorageUser("alice");
        deleteStorageUser("bob");
    }

    // ---------------------------------------------------------------- helpers

    private JsonNode register(String username, String fullName, String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("fullName", fullName, "username", username,
                                "email", email, "password", PASSWORD))))
                .andExpect(status().isCreated())
                .andReturn();
        return json(result, "data");
    }

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    private JsonNode body(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private JsonNode json(MvcResult result, String field) throws Exception {
        return body(result).path(field);
    }

    private void deleteStorageUser(String username) {
        Path userDir = storageService.getRoot().resolve(username);
        if (Files.exists(userDir)) {
            storageService.deleteRecursively(userDir);
        }
    }

    private Website createWebsite(String ownerUsername, String name, String slug, String description,
                                  DeploymentStatus status) {
        User user = userRepository.findByUsername(ownerUsername).orElseThrow();
        Website website = new Website(user, name, slug, description, status);
        return websiteRepository.saveAndFlush(website);
    }

    private Website publishWebsite(String ownerUsername, String name, String slug) {
        Website website = createWebsite(ownerUsername, name, slug, "Published site", DeploymentStatus.PUBLISHED);
        website.setStoragePath(ownerUsername + "/" + slug + "/releases/v1");
        website.setEntryFile("index.html");
        return websiteRepository.saveAndFlush(website);
    }

    private Deployment createDeployment(Website website, int version, DeploymentStatus status, Instant uploadedAt) {
        Deployment deployment = new Deployment(website, version);
        deployment.setStatus(status);
        deployment.setFileCount(version + 1);
        deployment.setTotalSize(1024L * version);
        if (uploadedAt != null) {
            ReflectionTestUtils.setField(deployment, "uploadedAt", uploadedAt);
        }
        if (status == DeploymentStatus.PUBLISHED) {
            deployment.setDeployedAt(uploadedAt == null ? Instant.now() : uploadedAt.plusSeconds(2));
        }
        if (status == DeploymentStatus.FAILED) {
            deployment.setErrorMessage("Missing index.html at the archive root.");
        }
        return deploymentRepository.saveAndFlush(deployment);
    }

    private MvcResult getWithToken(String url, String token) throws Exception {
        return mockMvc.perform(get(url).header(HttpHeaders.AUTHORIZATION, "Bearer " + token)).andReturn();
    }

    private MvcResult deleteWithToken(String url, String token) throws Exception {
        return mockMvc.perform(delete(url).header(HttpHeaders.AUTHORIZATION, "Bearer " + token)).andReturn();
    }

    // ------------------------------------------------------------------ tests

    @Test
    void listIsOwnerScopedAndSupportsSearchFilterSortAndPagination() throws Exception {
        createWebsite("alice", "Portfolio Site", "portfolio", "My personal work", DeploymentStatus.PUBLISHED);
        createWebsite("alice", "Recipe Book", "recipes", "Cooking 100% fun", DeploymentStatus.FAILED);
        createWebsite("alice", "Landing Page", "landing", "Product launch", DeploymentStatus.DEPLOYING);
        createWebsite("bob", "Bob Portfolio", "portfolio", "Bob's work", DeploymentStatus.PUBLISHED);

        // Default listing: only Alice's three websites, newest id first, no internal fields.
        MvcResult all = mockMvc.perform(get("/api/websites").header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.content.length()").value(3))
                .andExpect(jsonPath("$.data.totalElements").value(3))
                .andExpect(jsonPath("$.data.page").value(0))
                .andExpect(jsonPath("$.data.size").value(12))
                .andExpect(jsonPath("$.data.first").value(true))
                .andExpect(jsonPath("$.data.last").value(true))
                .andExpect(jsonPath("$.data.content[0].projectName").value("Landing Page"))
                .andExpect(jsonPath("$.data.content[0].url").value("/sites/alice/landing/"))
                .andExpect(jsonPath("$.data.content[0].storagePath").doesNotExist())
                .andReturn();
        assertThat(all.getResponse().getContentAsString(StandardCharsets.UTF_8)).doesNotContain("Bob Portfolio");

        // Search is case-insensitive across name, slug and description.
        assertThat(listNames("?search=PORTFOLIO")).containsExactly("Portfolio Site");
        assertThat(listNames("?search=RECIPE")).containsExactly("Recipe Book");
        assertThat(listNames("?search=personal")).containsExactly("Portfolio Site");
        // LIKE wildcards are treated literally.
        assertThat(listNamesWithParam("search", "%")).containsExactly("Recipe Book");
        assertThat(listNamesWithParam("search", "_")).isEmpty();
        assertThat(listNamesWithParam("search", "\\")).isEmpty();
        assertThat(listNames("?search=does-not-exist")).isEmpty();

        // Status filter.
        assertThat(listNames("?status=FAILED")).containsExactly("Recipe Book");
        assertThat(listNames("?status=published")).containsExactly("Portfolio Site");
        assertThat(listNames("?status=ALL")).hasSize(3);

        // Sorting.
        assertThat(listNames("?sort=name,asc")).containsExactly("Landing Page", "Portfolio Site", "Recipe Book");
        assertThat(listNames("?sort=name,desc")).containsExactly("Recipe Book", "Portfolio Site", "Landing Page");
        assertThat(listNames("?sort=slug,asc")).containsExactly("Landing Page", "Portfolio Site", "Recipe Book");

        // Pagination (size is clamped to 50, page to >= 0).
        mockMvc.perform(get("/api/websites?page=1&size=2&sort=name,asc")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content.length()").value(1))
                .andExpect(jsonPath("$.data.content[0].projectName").value("Recipe Book"))
                .andExpect(jsonPath("$.data.page").value(1))
                .andExpect(jsonPath("$.data.size").value(2))
                .andExpect(jsonPath("$.data.totalPages").value(2))
                .andExpect(jsonPath("$.data.first").value(false))
                .andExpect(jsonPath("$.data.last").value(true));

        mockMvc.perform(get("/api/websites?page=-5&size=999")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page").value(0))
                .andExpect(jsonPath("$.data.size").value(50));

        // Invalid filters are rejected safely.
        assertError(getWithToken("/api/websites?status=NOPE", aliceToken), 400, "BAD_REQUEST");
        assertError(getWithToken("/api/websites?sort=hacker,asc", aliceToken), 400, "BAD_REQUEST");
        assertError(getWithToken("/api/websites?sort=name,sideways", aliceToken), 400, "BAD_REQUEST");
        assertError(getWithToken("/api/websites?search=" + "x".repeat(101), aliceToken), 400, "BAD_REQUEST");

        // Bob only sees his own website.
        assertThat(listNames("?search=", bobToken)).containsExactly("Bob Portfolio");

        // Unauthenticated requests are rejected.
        mockMvc.perform(get("/api/websites")).andExpect(status().isUnauthorized());
    }

    private List<String> listNames(String query) throws Exception {
        return listNames(query, aliceToken);
    }

    private List<String> listNamesWithParam(String name, String value) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/websites").param(name, value)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode content = json(result, "data").path("content");
        List<String> names = new ArrayList<>();
        content.forEach(node -> names.add(node.path("projectName").asText()));
        return names;
    }

    private List<String> listNames(String query, String token) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/websites" + query)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode content = json(result, "data").path("content");
        List<String> names = new ArrayList<>();
        content.forEach(node -> names.add(node.path("projectName").asText()));
        return names;
    }

    private void assertError(MvcResult result, int expectedStatus, String expectedCode) throws Exception {
        assertThat(result.getResponse().getStatus()).isEqualTo(expectedStatus);
        JsonNode error = body(result);
        assertThat(error.path("success").asBoolean()).isFalse();
        assertThat(error.path("code").asText()).isEqualTo(expectedCode);
    }

    @Test
    void getWebsiteReturnsOwnedDetailsAndHidesOtherUsersWebsites() throws Exception {
        Website aliceSite = publishWebsite("alice", "Portfolio", "portfolio");
        Website bobSite = publishWebsite("bob", "Bob Site", "bob-site");

        mockMvc.perform(get("/api/websites/" + aliceSite.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(aliceSite.getId()))
                .andExpect(jsonPath("$.data.projectName").value("Portfolio"))
                .andExpect(jsonPath("$.data.projectSlug").value("portfolio"))
                .andExpect(jsonPath("$.data.status").value("PUBLISHED"))
                .andExpect(jsonPath("$.data.url").value("/sites/alice/portfolio/"))
                .andExpect(jsonPath("$.data.entryFile").value("index.html"))
                .andExpect(jsonPath("$.data.storagePath").doesNotExist())
                .andExpect(jsonPath("$.data.user").doesNotExist());

        // IDOR attempt: Alice asks for Bob's website -> indistinguishable from missing.
        MvcResult idor = getWithToken("/api/websites/" + bobSite.getId(), aliceToken);
        assertError(idor, 404, "NOT_FOUND");
        assertThat(body(idor).path("message").asText()).isEqualTo("Website not found.");

        assertError(getWithToken("/api/websites/999999", aliceToken), 404, "NOT_FOUND");
        assertError(getWithToken("/api/websites/not-a-number", aliceToken), 400, "BAD_REQUEST");
    }

    @Test
    void updateWebsiteValidatesInputAndEnforcesSlugUniquenessPerOwner() throws Exception {
        Website portfolio = createWebsite("alice", "Portfolio", "portfolio", "Old", DeploymentStatus.PUBLISHED);
        Website recipes = createWebsite("alice", "Recipes", "recipes", null, DeploymentStatus.PUBLISHED);
        createWebsite("bob", "Shared Name", "shared-slug", null, DeploymentStatus.PUBLISHED);

        // Rename name, slug (normalized to lowercase) and description (trimmed).
        mockMvc.perform(put("/api/websites/" + portfolio.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("projectName", "  New Name  ", "projectSlug", "Portfolio-2",
                                "description", "  Updated description  "))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.projectName").value("New Name"))
                .andExpect(jsonPath("$.data.projectSlug").value("portfolio-2"))
                .andExpect(jsonPath("$.data.description").value("Updated description"))
                .andExpect(jsonPath("$.data.url").value("/sites/alice/portfolio-2/"));

        // Saving with the same slug is allowed.
        mockMvc.perform(put("/api/websites/" + portfolio.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("projectName", "New Name", "projectSlug", "portfolio-2"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.description").doesNotExist());

        // Slug already used by another of Alice's websites -> 409 with field error.
        mockMvc.perform(put("/api/websites/" + portfolio.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("projectName", "New Name", "projectSlug", "RECIPES"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SLUG_TAKEN"))
                .andExpect(jsonPath("$.fieldErrors.projectSlug").isNotEmpty());
        assertThat(websiteRepository.findById(portfolio.getId()).orElseThrow().getProjectSlug())
                .isEqualTo("portfolio-2");

        // Bob may use a slug that Alice does not own: uniqueness is per owner.
        mockMvc.perform(put("/api/websites/" + portfolio.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("projectName", "New Name", "projectSlug", "shared-slug"))))
                .andExpect(status().isOk());
        assertThat(websiteRepository.findById(recipes.getId()).orElseThrow().getProjectSlug()).isEqualTo("recipes");

        // Validation failures.
        mockMvc.perform(put("/api/websites/" + portfolio.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("projectName", "A", "projectSlug", "valid-slug"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors.projectName").isNotEmpty());

        // Trims down to one character: rejected by the service after trimming.
        mockMvc.perform(put("/api/websites/" + portfolio.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("projectName", "  A  ", "projectSlug", "valid-slug"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors.projectName").isNotEmpty());

        for (String badSlug : List.of("ab", "-abc", "abc-", "bad slug", "under_score", "a".repeat(61))) {
            mockMvc.perform(put("/api/websites/" + portfolio.getId())
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("projectName", "Valid Name", "projectSlug", badSlug))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                    .andExpect(jsonPath("$.fieldErrors.projectSlug").isNotEmpty());
        }

        mockMvc.perform(put("/api/websites/" + portfolio.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("projectName", "Valid Name", "projectSlug", "valid-slug",
                                "description", "x".repeat(501)))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.description").isNotEmpty());

        // IDOR: Alice cannot update Bob's website.
        Website bobWebsite = websiteRepository.findByUserIdAndProjectSlug(bobId, "shared-slug").orElseThrow();
        mockMvc.perform(put("/api/websites/" + bobWebsite.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("projectName", "Hacked", "projectSlug", "hacked"))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        assertThat(websiteRepository.findById(bobWebsite.getId()).orElseThrow().getProjectName())
                .isEqualTo("Shared Name");
        assertThat(websiteRepository.findById(bobWebsite.getId()).orElseThrow().getProjectSlug())
                .isEqualTo("shared-slug");
    }

    @Test
    void renamingSlugMovesStoredReleasesAndUpdatesStoragePath() throws Exception {
        Website website = publishWebsite("alice", "My Site", "old-site");
        createDeployment(website, 1, DeploymentStatus.PUBLISHED, Instant.parse("2026-12-01T10:00:00Z"));
        Path oldRelease = storageService.releaseDirectory("alice", "old-site", 1);
        Files.createDirectories(oldRelease);
        Files.writeString(oldRelease.resolve("index.html"), "<h1>Hello</h1>");
        Files.createDirectories(oldRelease.resolve("assets"));
        Files.writeString(oldRelease.resolve("assets/app.js"), "console.log('ok');");

        mockMvc.perform(put("/api/websites/" + website.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("projectName", "My Site", "projectSlug", "new-site"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.projectSlug").value("new-site"))
                .andExpect(jsonPath("$.data.url").value("/sites/alice/new-site/"));

        Website updated = websiteRepository.findById(website.getId()).orElseThrow();
        assertThat(updated.getStoragePath()).isEqualTo("alice/new-site/releases/v1");
        assertThat(updated.getEntryFile()).isEqualTo("index.html");
        assertThat(Files.exists(storageService.websiteRoot("alice", "old-site"))).isFalse();
        Path newRelease = storageService.releaseDirectory("alice", "new-site", 1);
        assertThat(Files.readString(newRelease.resolve("index.html"))).isEqualTo("<h1>Hello</h1>");
        assertThat(Files.readString(newRelease.resolve("assets/app.js"))).isEqualTo("console.log('ok');");

        // The status endpoint still reports the active release under the new slug.
        mockMvc.perform(get("/api/websites/" + website.getId() + "/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.activeVersion").value(1))
                .andExpect(jsonPath("$.data.live").value(true));
    }

    @Test
    void deleteWebsiteRemovesDeploymentsAndFilesOnlyForTheOwner() throws Exception {
        Website target = publishWebsite("alice", "To Delete", "to-delete");
        createDeployment(target, 1, DeploymentStatus.PUBLISHED, Instant.parse("2026-12-01T10:00:00Z"));
        createDeployment(target, 2, DeploymentStatus.FAILED, Instant.parse("2026-12-02T10:00:00Z"));
        Path targetFile = storageService.releaseDirectory("alice", "to-delete", 1).resolve("index.html");
        Files.createDirectories(targetFile.getParent());
        Files.writeString(targetFile, "delete me");

        Website keep = publishWebsite("alice", "Keep Me", "keep-me");
        createDeployment(keep, 1, DeploymentStatus.PUBLISHED, Instant.parse("2026-12-01T10:00:00Z"));
        Path keepFile = storageService.releaseDirectory("alice", "keep-me", 1).resolve("index.html");
        Files.createDirectories(keepFile.getParent());
        Files.writeString(keepFile, "keep me");

        Website bobSite = publishWebsite("bob", "Bob Site", "bob-site");
        Deployment bobDeployment = createDeployment(bobSite, 1, DeploymentStatus.PUBLISHED,
                Instant.parse("2026-12-01T10:00:00Z"));
        Path bobFile = storageService.releaseDirectory("bob", "bob-site", 1).resolve("index.html");
        Files.createDirectories(bobFile.getParent());
        Files.writeString(bobFile, "bob's");

        // IDOR: Alice cannot delete Bob's website.
        assertError(deleteWithToken("/api/websites/" + bobSite.getId(), aliceToken), 404, "NOT_FOUND");
        assertThat(websiteRepository.existsById(bobSite.getId())).isTrue();
        assertThat(Files.exists(bobFile)).isTrue();

        mockMvc.perform(delete("/api/websites/" + target.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));

        assertThat(websiteRepository.existsById(target.getId())).isFalse();
        assertThat(deploymentRepository.findByWebsiteIdOrderByDeploymentVersionDesc(target.getId())).isEmpty();
        assertThat(Files.exists(storageService.websiteRoot("alice", "to-delete"))).isFalse();

        // Unrelated data is untouched.
        assertThat(websiteRepository.existsById(keep.getId())).isTrue();
        assertThat(deploymentRepository.findByWebsiteIdOrderByDeploymentVersionDesc(keep.getId())).hasSize(1);
        assertThat(Files.readString(keepFile)).isEqualTo("keep me");
        assertThat(websiteRepository.existsById(bobSite.getId())).isTrue();
        assertThat(deploymentRepository.existsById(bobDeployment.getId())).isTrue();
        assertThat(Files.readString(bobFile)).isEqualTo("bob's");

        // Deleting again returns 404.
        assertError(deleteWithToken("/api/websites/" + target.getId(), aliceToken), 404, "NOT_FOUND");
    }

    @Test
    void deploymentsAndStatusAreOwnerScopedAndReportActiveRelease() throws Exception {
        Website website = publishWebsite("alice", "Portfolio", "portfolio");
        Instant t1 = Instant.parse("2026-12-01T10:00:00Z");
        Instant t2 = Instant.parse("2026-12-02T10:00:00Z");
        Deployment v1 = createDeployment(website, 1, DeploymentStatus.PUBLISHED, t1);
        Deployment v2 = createDeployment(website, 2, DeploymentStatus.FAILED, t2);

        mockMvc.perform(get("/api/websites/" + website.getId() + "/deployments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].id").value(v2.getId()))
                .andExpect(jsonPath("$.data[0].deploymentVersion").value(2))
                .andExpect(jsonPath("$.data[0].status").value("FAILED"))
                .andExpect(jsonPath("$.data[0].errorMessage").value("Missing index.html at the archive root."))
                .andExpect(jsonPath("$.data[0].active").value(false))
                .andExpect(jsonPath("$.data[0].uploadedAt").value("2026-12-02T10:00:00Z"))
                .andExpect(jsonPath("$.data[1].id").value(v1.getId()))
                .andExpect(jsonPath("$.data[1].status").value("PUBLISHED"))
                .andExpect(jsonPath("$.data[1].active").value(true))
                .andExpect(jsonPath("$.data[1].deployedAt").value("2026-12-01T10:00:02Z"))
                .andExpect(jsonPath("$.data[1].errorMessage").doesNotExist())
                .andExpect(jsonPath("$.data[1].storagePath").doesNotExist());

        mockMvc.perform(get("/api/websites/" + website.getId() + "/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.websiteId").value(website.getId()))
                .andExpect(jsonPath("$.data.status").value("FAILED"))
                .andExpect(jsonPath("$.data.activeVersion").value(1))
                .andExpect(jsonPath("$.data.live").value(true))
                .andExpect(jsonPath("$.data.latestDeployment.id").value(v2.getId()))
                .andExpect(jsonPath("$.data.latestDeployment.errorMessage")
                        .value("Missing index.html at the archive root."));

        // Website without any deployment yet.
        Website empty = createWebsite("alice", "Fresh Site", "fresh-site", null, DeploymentStatus.UPLOADING);
        mockMvc.perform(get("/api/websites/" + empty.getId() + "/deployments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));
        mockMvc.perform(get("/api/websites/" + empty.getId() + "/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("UPLOADING"))
                .andExpect(jsonPath("$.data.live").value(false))
                .andExpect(jsonPath("$.data.activeVersion").doesNotExist())
                .andExpect(jsonPath("$.data.latestDeployment").doesNotExist());

        // Failed first upload: nothing live.
        Website failed = createWebsite("alice", "Broken Site", "broken-site", null, DeploymentStatus.FAILED);
        createDeployment(failed, 1, DeploymentStatus.FAILED, t2);
        mockMvc.perform(get("/api/websites/" + failed.getId() + "/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("FAILED"))
                .andExpect(jsonPath("$.data.live").value(false))
                .andExpect(jsonPath("$.data.activeVersion").doesNotExist())
                .andExpect(jsonPath("$.data.latestDeployment.status").value("FAILED"));

        // IDOR and missing resources.
        assertError(getWithToken("/api/websites/" + website.getId() + "/deployments", bobToken), 404, "NOT_FOUND");
        assertError(getWithToken("/api/websites/" + website.getId() + "/status", bobToken), 404, "NOT_FOUND");
        assertError(getWithToken("/api/websites/999999/status", aliceToken), 404, "NOT_FOUND");
        mockMvc.perform(get("/api/websites/" + website.getId() + "/status"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void dashboardShowsOwnCountsAndRecentDeployments() throws Exception {
        Website published1 = publishWebsite("alice", "Published One", "published-one");
        Website published2 = publishWebsite("alice", "Published Two", "published-two");
        Website failed = createWebsite("alice", "Failed One", "failed-one", null, DeploymentStatus.FAILED);
        Website building = createWebsite("alice", "Building", "building", null, DeploymentStatus.VALIDATING);

        Instant base = Instant.parse("2026-12-10T08:00:00Z");
        createDeployment(published1, 1, DeploymentStatus.PUBLISHED, base.plusSeconds(60));
        createDeployment(published2, 1, DeploymentStatus.PUBLISHED, base.plusSeconds(120));
        createDeployment(published1, 2, DeploymentStatus.PUBLISHED, base.plusSeconds(180));
        createDeployment(published2, 2, DeploymentStatus.PUBLISHED, base.plusSeconds(240));
        createDeployment(failed, 1, DeploymentStatus.FAILED, base.plusSeconds(300));
        createDeployment(building, 1, DeploymentStatus.VALIDATING, base.plusSeconds(360));

        Website bobSite = publishWebsite("bob", "Bob Published", "bob-published");
        createDeployment(bobSite, 1, DeploymentStatus.PUBLISHED, base.plusSeconds(999));

        mockMvc.perform(get("/api/dashboard").header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.totalWebsites").value(4))
                .andExpect(jsonPath("$.data.publishedWebsites").value(2))
                .andExpect(jsonPath("$.data.failedWebsites").value(1))
                .andExpect(jsonPath("$.data.inProgressWebsites").value(1))
                .andExpect(jsonPath("$.data.recentDeployments.length()").value(5))
                .andExpect(jsonPath("$.data.recentDeployments[0].projectName").value("Building"))
                .andExpect(jsonPath("$.data.recentDeployments[0].version").value(1))
                .andExpect(jsonPath("$.data.recentDeployments[0].status").value("VALIDATING"))
                .andExpect(jsonPath("$.data.recentDeployments[0].websiteId").value(building.getId()))
                .andExpect(jsonPath("$.data.recentDeployments[1].projectName").value("Failed One"))
                .andExpect(jsonPath("$.data.recentDeployments[2].projectName").value("Published Two"))
                .andExpect(jsonPath("$.data.recentDeployments[2].version").value(2))
                .andExpect(jsonPath("$.data.recentDeployments[3].projectName").value("Published One"))
                .andExpect(jsonPath("$.data.recentDeployments[3].version").value(2))
                .andExpect(jsonPath("$.data.recentDeployments[4].projectName").value("Published Two"))
                .andExpect(jsonPath("$.data.recentDeployments[4].version").value(1));

        mockMvc.perform(get("/api/dashboard").header(HttpHeaders.AUTHORIZATION, "Bearer " + bobToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalWebsites").value(1))
                .andExpect(jsonPath("$.data.publishedWebsites").value(1))
                .andExpect(jsonPath("$.data.failedWebsites").value(0))
                .andExpect(jsonPath("$.data.recentDeployments.length()").value(1))
                .andExpect(jsonPath("$.data.recentDeployments[0].projectName").value("Bob Published"));

        mockMvc.perform(get("/api/dashboard")).andExpect(status().isUnauthorized());
    }
}
