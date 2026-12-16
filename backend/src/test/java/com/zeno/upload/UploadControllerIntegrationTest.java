package com.zeno.upload;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zeno.entity.Deployment;
import com.zeno.entity.DeploymentStatus;
import com.zeno.entity.User;
import com.zeno.entity.Website;
import com.zeno.repository.DeploymentRepository;
import com.zeno.repository.UserRepository;
import com.zeno.repository.WebsiteRepository;
import com.zeno.service.DeploymentStateService;
import com.zeno.storage.StorageService;
import com.zeno.support.ZipTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.stream.Stream;

import static com.zeno.support.ZipTestSupport.bytes;
import static com.zeno.support.ZipTestSupport.dir;
import static com.zeno.support.ZipTestSupport.siteWith;
import static com.zeno.support.ZipTestSupport.text;
import static com.zeno.support.ZipTestSupport.zip;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class UploadControllerIntegrationTest {

    private static final String PASSWORD = "Str0ng!Pass1";
    private static final long PIPELINE_TIMEOUT_MS = 15_000;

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

    @Autowired
    private DeploymentStateService deploymentStateService;

    private String aliceToken;
    private String bobToken;
    private Long aliceId;

    @BeforeEach
    void setUp() throws Exception {
        deploymentRepository.deleteAllInBatch();
        websiteRepository.deleteAllInBatch();
        userRepository.deleteAll();
        storageService.cleanStaging();
        deleteStorageUser("alice");
        deleteStorageUser("bob");

        JsonNode alice = register("alice", "Alice Anderson", "alice@example.com");
        aliceToken = alice.path("accessToken").asText();
        aliceId = alice.path("user").path("id").asLong();
        JsonNode bob = register("bob", "Bob Brown", "bob@example.com");
        bobToken = bob.path("accessToken").asText();
    }

    @AfterEach
    void tearDown() {
        storageService.cleanStaging();
        deleteStorageUser("alice");
        deleteStorageUser("bob");
    }

    // ---------------------------------------------------------------- helpers

    private JsonNode register(String username, String fullName, String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fullName", fullName, "username", username,
                                "email", email, "password", PASSWORD))))
                .andExpect(status().isCreated())
                .andReturn();
        return body(result).path("data");
    }

    private JsonNode body(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private void deleteStorageUser(String username) {
        Path userDir = storageService.getRoot().resolve(username);
        if (Files.exists(userDir)) {
            storageService.deleteRecursively(userDir);
        }
    }

    private MvcResult upload(String token, String projectName, String projectSlug, String description,
                             Long websiteId, String filename, byte[] content) throws Exception {
        MockMultipartHttpServletRequestBuilder request = multipart("/api/websites/upload");
        if (content != null) {
            request.file(new MockMultipartFile("file", filename, "application/zip", content));
        }
        if (projectName != null) {
            request.param("projectName", projectName);
        }
        if (projectSlug != null) {
            request.param("projectSlug", projectSlug);
        }
        if (description != null) {
            request.param("description", description);
        }
        if (websiteId != null) {
            request.param("websiteId", websiteId.toString());
        }
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token)).andReturn();
    }

    private JsonNode uploadAccepted(String token, String projectName, String projectSlug, String description,
                                    Long websiteId, byte[] content) throws Exception {
        MvcResult result = upload(token, projectName, projectSlug, description, websiteId, "site.zip", content);
        assertThat(result.getResponse().getStatus())
                .as("upload response: %s", result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .isEqualTo(202);
        JsonNode body = body(result);
        assertThat(body.path("success").asBoolean()).isTrue();
        return body.path("data");
    }

    private Deployment awaitTerminal(Long deploymentId) throws InterruptedException {
        long deadline = System.currentTimeMillis() + PIPELINE_TIMEOUT_MS;
        while (System.currentTimeMillis() < deadline) {
            Deployment deployment = deploymentRepository.findById(deploymentId).orElseThrow();
            if (deployment.getStatus().isTerminal()) {
                awaitStagingEmpty();
                return deploymentRepository.findById(deploymentId).orElseThrow();
            }
            Thread.sleep(25);
        }
        Deployment last = deploymentRepository.findById(deploymentId).orElse(null);
        throw new AssertionError("Deployment " + deploymentId + " did not finish in time; last status="
                + (last == null ? "missing" : last.getStatus()));
    }

    private void awaitStagingEmpty() throws InterruptedException {
        Path staging = storageService.getStagingRoot();
        long deadline = System.currentTimeMillis() + 5_000;
        while (System.currentTimeMillis() < deadline) {
            if (!Files.isDirectory(staging)) {
                return;
            }
            try (Stream<Path> children = Files.list(staging)) {
                if (children.findAny().isEmpty()) {
                    return;
                }
            } catch (IOException ex) {
                return;
            }
            Thread.sleep(25);
        }
        throw new AssertionError("Staging directory was not cleaned up: " + staging);
    }

    private void assertError(MvcResult result, int expectedStatus, String expectedCode) throws Exception {
        assertThat(result.getResponse().getStatus())
                .as("response body: %s", result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .isEqualTo(expectedStatus);
        JsonNode error = body(result);
        assertThat(error.path("success").asBoolean()).isFalse();
        assertThat(error.path("code").asText()).isEqualTo(expectedCode);
    }

    // ------------------------------------------------------------------ tests

    @Test
    void newWebsiteUploadRunsPipelinePublishesReleaseAndCleansStaging() throws Exception {
        JsonNode accepted = uploadAccepted(aliceToken, "My Portfolio", "portfolio", "  Personal site  ",
                null, ZipTestSupport.simpleSite());

        long websiteId = accepted.path("websiteId").asLong();
        long deploymentId = accepted.path("deploymentId").asLong();
        assertThat(accepted.path("deploymentVersion").asInt()).isEqualTo(1);
        assertThat(accepted.path("status").asText()).isEqualTo("UPLOADING");
        assertThat(accepted.path("url").asText()).isEqualTo("/sites/alice/portfolio/");

        Deployment finished = awaitTerminal(deploymentId);
        assertThat(finished.getStatus()).isEqualTo(DeploymentStatus.PUBLISHED);
        assertThat(finished.getErrorMessage()).isNull();
        assertThat(finished.getFileCount()).isEqualTo(4);
        assertThat(finished.getTotalSize()).isPositive();
        assertThat(finished.getDeployedAt()).isNotNull();

        Website website = websiteRepository.findById(websiteId).orElseThrow();
        assertThat(website.getProjectName()).isEqualTo("My Portfolio");
        assertThat(website.getProjectSlug()).isEqualTo("portfolio");
        assertThat(website.getDescription()).isEqualTo("Personal site");
        assertThat(website.getDeploymentStatus()).isEqualTo(DeploymentStatus.PUBLISHED);
        assertThat(website.getStoragePath()).isEqualTo("alice/portfolio/releases/v1");
        assertThat(website.getEntryFile()).isEqualTo("index.html");

        Path release = storageService.releaseDirectory("alice", "portfolio", 1);
        assertThat(Files.readString(release.resolve("index.html"))).contains("Hello Zeno");
        assertThat(Files.readString(release.resolve("css/style.css"))).contains("#0f172a");
        assertThat(Files.readString(release.resolve("js/app.js"))).contains("console.log");
        assertThat(Files.readAllBytes(release.resolve("assets/logo.png"))).hasSize(12);
        assertThat(Files.exists(release.resolve("assets"))).isTrue();
        // Junk directories are never materialised.
        assertThat(Files.exists(storageService.getStagingRoot().resolve("x"))).isFalse();

        // Status, details and deployment history reflect the published release.
        mockMvc.perform(get("/api/websites/" + websiteId + "/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PUBLISHED"))
                .andExpect(jsonPath("$.data.activeVersion").value(1))
                .andExpect(jsonPath("$.data.live").value(true))
                .andExpect(jsonPath("$.data.latestDeployment.id").value(deploymentId))
                .andExpect(jsonPath("$.data.latestDeployment.status").value("PUBLISHED"))
                .andExpect(jsonPath("$.data.latestDeployment.fileCount").value(4));

        mockMvc.perform(get("/api/websites/" + websiteId + "/deployments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].active").value(true))
                .andExpect(jsonPath("$.data[0].deploymentVersion").value(1));

        mockMvc.perform(get("/api/websites").header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].projectName").value("My Portfolio"))
                .andExpect(jsonPath("$.data.content[0].status").value("PUBLISHED"));

        mockMvc.perform(get("/api/dashboard").header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalWebsites").value(1))
                .andExpect(jsonPath("$.data.publishedWebsites").value(1))
                .andExpect(jsonPath("$.data.inProgressWebsites").value(0))
                .andExpect(jsonPath("$.data.failedWebsites").value(0));

        // Bob cannot see Alice's website or its deployments.
        mockMvc.perform(get("/api/websites/" + websiteId).header(HttpHeaders.AUTHORIZATION, "Bearer " + bobToken))
                .andExpect(status().isNotFound());
    }

    @Test
    void uploadValidatesMetadataFileAndDuplicates() throws Exception {
        // No file part at all.
        MvcResult noFile = mockMvc.perform(multipart("/api/websites/upload")
                        .param("projectName", "No File")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andReturn();
        assertError(noFile, 400, "VALIDATION_FAILED");
        assertThat(body(noFile).path("fieldErrors").has("file")).isTrue();

        // Empty file, wrong extension and missing project name are reported together.
        MvcResult multi = upload(aliceToken, null, null, null, null, "site.zip", new byte[0]);
        assertError(multi, 400, "VALIDATION_FAILED");
        JsonNode fields = body(multi).path("fieldErrors");
        assertThat(fields.has("file")).isTrue();
        assertThat(fields.has("projectName")).isTrue();

        MvcResult wrongExtension = upload(aliceToken, "Valid Name", null, null, null, "site.tar", ZipTestSupport.simpleSite());
        assertError(wrongExtension, 400, "VALIDATION_FAILED");
        assertThat(body(wrongExtension).path("fieldErrors").has("file")).isTrue();

        // Too-short name, invalid slug, too-long description.
        MvcResult badFields = upload(aliceToken, " A ", "-bad slug-", "x".repeat(501), null, "site.zip",
                ZipTestSupport.simpleSite());
        assertError(badFields, 400, "VALIDATION_FAILED");
        JsonNode badFieldErrors = body(badFields).path("fieldErrors");
        assertThat(badFieldErrors.has("projectName")).isTrue();
        assertThat(badFieldErrors.has("projectSlug")).isTrue();
        assertThat(badFieldErrors.has("description")).isTrue();

        // Nothing was created by rejected requests.
        assertThat(websiteRepository.count()).isZero();
        assertThat(deploymentRepository.count()).isZero();
        assertThat(storageService.getStagingRoot()).satisfies(staging -> {
            if (Files.isDirectory(staging)) {
                try (Stream<Path> children = Files.list(staging)) {
                    assertThat(children.findAny()).isEmpty();
                } catch (IOException ex) {
                    throw new AssertionError(ex);
                }
            }
        });

        // Explicit slug is normalized to lowercase and duplicate slugs are rejected per owner.
        JsonNode first = uploadAccepted(aliceToken, "First Site", "  My-Site  ", null, null,
                ZipTestSupport.simpleSite());
        assertThat(awaitTerminal(first.path("deploymentId").asLong()).getStatus()).isEqualTo(DeploymentStatus.PUBLISHED);
        assertThat(websiteRepository.findById(first.path("websiteId").asLong()).orElseThrow().getProjectSlug())
                .isEqualTo("my-site");

        MvcResult duplicate = upload(aliceToken, "Second Site", "MY-SITE", null, null, "site.zip",
                ZipTestSupport.simpleSite());
        assertError(duplicate, 409, "SLUG_TAKEN");
        assertThat(body(duplicate).path("fieldErrors").has("projectSlug")).isTrue();

        // Bob may use the same slug: slugs are unique per owner.
        JsonNode bobUpload = uploadAccepted(bobToken, "Bob Site", "my-site", null, null,
                ZipTestSupport.simpleSite());
        assertThat(awaitTerminal(bobUpload.path("deploymentId").asLong()).getStatus())
                .isEqualTo(DeploymentStatus.PUBLISHED);
        assertThat(bobUpload.path("url").asText()).isEqualTo("/sites/bob/my-site/");

        // Unauthenticated uploads are rejected.
        MvcResult anonymous = mockMvc.perform(multipart("/api/websites/upload")
                        .file(new MockMultipartFile("file", "site.zip", "application/zip", ZipTestSupport.simpleSite()))
                        .param("projectName", "Anon Site"))
                .andReturn();
        assertThat(anonymous.getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    void generatedSlugsAreDerivedFromNameAndSuffixedWhenTaken() throws Exception {
        JsonNode first = uploadAccepted(aliceToken, "Café Résumé — 2026!", null, null, null,
                ZipTestSupport.simpleSite());
        Long firstId = first.path("websiteId").asLong();
        assertThat(awaitTerminal(first.path("deploymentId").asLong()).getStatus()).isEqualTo(DeploymentStatus.PUBLISHED);
        assertThat(websiteRepository.findById(firstId).orElseThrow().getProjectSlug()).isEqualTo("cafe-resume-2026");

        // Same generated slug again -> -2 suffix.
        JsonNode second = uploadAccepted(aliceToken, "Café Résumé — 2026!", null, null, null,
                ZipTestSupport.simpleSite());
        Long secondId = second.path("websiteId").asLong();
        assertThat(awaitTerminal(second.path("deploymentId").asLong()).getStatus()).isEqualTo(DeploymentStatus.PUBLISHED);
        assertThat(websiteRepository.findById(secondId).orElseThrow().getProjectSlug()).isEqualTo("cafe-resume-2026-2");
        assertThat(second.path("url").asText()).isEqualTo("/sites/alice/cafe-resume-2026-2/");

        // Names that produce short/empty slugs fall back to a valid slug.
        JsonNode shortName = uploadAccepted(aliceToken, "Q!", null, null, null, ZipTestSupport.simpleSite());
        assertThat(awaitTerminal(shortName.path("deploymentId").asLong()).getStatus()).isEqualTo(DeploymentStatus.PUBLISHED);
        assertThat(websiteRepository.findById(shortName.path("websiteId").asLong()).orElseThrow().getProjectSlug())
                .isEqualTo("site");

        JsonNode shortNameAgain = uploadAccepted(aliceToken, "??", null, null, null, ZipTestSupport.simpleSite());
        assertThat(awaitTerminal(shortNameAgain.path("deploymentId").asLong()).getStatus()).isEqualTo(DeploymentStatus.PUBLISHED);
        assertThat(websiteRepository.findById(shortNameAgain.path("websiteId").asLong()).orElseThrow().getProjectSlug())
                .isEqualTo("site-2");
    }

    @Test
    void failedRedeployKeepsPreviousReleaseLiveAndNextVersionPublishes() throws Exception {
        JsonNode v1 = uploadAccepted(aliceToken, "Portfolio", "portfolio", null, null, ZipTestSupport.simpleSite());
        long websiteId = v1.path("websiteId").asLong();
        assertThat(awaitTerminal(v1.path("deploymentId").asLong()).getStatus()).isEqualTo(DeploymentStatus.PUBLISHED);

        // v2 is missing index.html at the archive root -> FAILED, v1 stays live.
        JsonNode v2 = uploadAccepted(aliceToken, "Ignored Name", "ignored-slug", null, websiteId,
                zip(text("about.html", "<h1>About</h1>")));
        assertThat(v2.path("websiteId").asLong()).isEqualTo(websiteId);
        assertThat(v2.path("deploymentVersion").asInt()).isEqualTo(2);
        Deployment failed = awaitTerminal(v2.path("deploymentId").asLong());
        assertThat(failed.getStatus()).isEqualTo(DeploymentStatus.FAILED);
        assertThat(failed.getErrorMessage()).contains("Missing index.html at the archive root");

        Website afterFailure = websiteRepository.findById(websiteId).orElseThrow();
        assertThat(afterFailure.getProjectName()).isEqualTo("Portfolio");
        assertThat(afterFailure.getProjectSlug()).isEqualTo("portfolio");
        assertThat(afterFailure.getDeploymentStatus()).isEqualTo(DeploymentStatus.FAILED);
        assertThat(afterFailure.getStoragePath()).isEqualTo("alice/portfolio/releases/v1");
        assertThat(Files.readString(storageService.releaseDirectory("alice", "portfolio", 1).resolve("index.html")))
                .contains("Hello Zeno");
        assertThat(Files.exists(storageService.releaseDirectory("alice", "portfolio", 2))).isFalse();

        mockMvc.perform(get("/api/websites/" + websiteId + "/status")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("FAILED"))
                .andExpect(jsonPath("$.data.activeVersion").value(1))
                .andExpect(jsonPath("$.data.live").value(true))
                .andExpect(jsonPath("$.data.latestDeployment.deploymentVersion").value(2))
                .andExpect(jsonPath("$.data.latestDeployment.errorMessage")
                        .value(failed.getErrorMessage()));

        // v3 succeeds and atomically switches the live release.
        JsonNode v3 = uploadAccepted(aliceToken, null, null, null, websiteId,
                siteWith("<h1>Version Three</h1>", dir("assets"), text("assets/new.css", ".new{}")));
        assertThat(v3.path("deploymentVersion").asInt()).isEqualTo(3);
        Deployment published = awaitTerminal(v3.path("deploymentId").asLong());
        assertThat(published.getStatus()).isEqualTo(DeploymentStatus.PUBLISHED);
        assertThat(published.getFileCount()).isEqualTo(2);

        Website afterV3 = websiteRepository.findById(websiteId).orElseThrow();
        assertThat(afterV3.getDeploymentStatus()).isEqualTo(DeploymentStatus.PUBLISHED);
        assertThat(afterV3.getStoragePath()).isEqualTo("alice/portfolio/releases/v3");
        assertThat(Files.readString(storageService.releaseDirectory("alice", "portfolio", 3).resolve("index.html")))
                .isEqualTo("<h1>Version Three</h1>");
        assertThat(Files.readString(storageService.releaseDirectory("alice", "portfolio", 1).resolve("index.html")))
                .contains("Hello Zeno");

        mockMvc.perform(get("/api/websites/" + websiteId + "/deployments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(3))
                .andExpect(jsonPath("$.data[0].deploymentVersion").value(3))
                .andExpect(jsonPath("$.data[0].status").value("PUBLISHED"))
                .andExpect(jsonPath("$.data[0].active").value(true))
                .andExpect(jsonPath("$.data[1].deploymentVersion").value(2))
                .andExpect(jsonPath("$.data[1].status").value("FAILED"))
                .andExpect(jsonPath("$.data[1].active").value(false))
                .andExpect(jsonPath("$.data[2].deploymentVersion").value(1))
                .andExpect(jsonPath("$.data[2].status").value("PUBLISHED"))
                .andExpect(jsonPath("$.data[2].active").value(false));
    }

    @Test
    void redeployEnforcesOwnershipAndRejectsConcurrentDeployments() throws Exception {
        JsonNode v1 = uploadAccepted(aliceToken, "Portfolio", "portfolio", null, null, ZipTestSupport.simpleSite());
        long websiteId = v1.path("websiteId").asLong();
        awaitTerminal(v1.path("deploymentId").asLong());

        // IDOR: Bob cannot upload a new version to Alice's website.
        MvcResult idor = upload(bobToken, null, null, null, websiteId, "site.zip", ZipTestSupport.simpleSite());
        assertError(idor, 404, "NOT_FOUND");
        assertThat(deploymentRepository.findByWebsiteIdOrderByDeploymentVersionDesc(websiteId)).hasSize(1);

        // Unknown website id.
        MvcResult missing = upload(aliceToken, null, null, null, 999999L, "site.zip", ZipTestSupport.simpleSite());
        assertError(missing, 404, "NOT_FOUND");

        // A deployment already in progress blocks a second upload for the same website.
        Website website = websiteRepository.findById(websiteId).orElseThrow();
        User alice = userRepository.findByUsername("alice").orElseThrow();
        assertThat(website.getUser().getId()).isEqualTo(aliceId).isEqualTo(alice.getId());
        Deployment inProgress = new Deployment(website, 2);
        inProgress.setStatus(DeploymentStatus.EXTRACTING);
        deploymentRepository.saveAndFlush(inProgress);

        MvcResult conflict = upload(aliceToken, null, null, null, websiteId, "site.zip", ZipTestSupport.simpleSite());
        assertError(conflict, 409, "DEPLOYMENT_IN_PROGRESS");
        assertThat(deploymentRepository.findByWebsiteIdOrderByDeploymentVersionDesc(websiteId)).hasSize(2);

        // Once that deployment is resolved, uploads work again.
        inProgress.setStatus(DeploymentStatus.FAILED);
        deploymentRepository.saveAndFlush(inProgress);
        JsonNode v3 = uploadAccepted(aliceToken, null, null, null, websiteId, ZipTestSupport.simpleSite());
        assertThat(v3.path("deploymentVersion").asInt()).isEqualTo(3);
        assertThat(awaitTerminal(v3.path("deploymentId").asLong()).getStatus()).isEqualTo(DeploymentStatus.PUBLISHED);
    }

    @Test
    void unsafeOrInvalidArchivesFailWithSafeMessagesAndLeaveNoActiveRelease() throws Exception {
        // Missing root index.html (index only nested in a folder).
        JsonNode missingIndex = uploadAccepted(aliceToken, "Nested", "nested", null, null,
                zip(text("site/index.html", "<h1>Nested</h1>")));
        Deployment nestedFail = awaitTerminal(missingIndex.path("deploymentId").asLong());
        assertThat(nestedFail.getStatus()).isEqualTo(DeploymentStatus.FAILED);
        assertThat(nestedFail.getErrorMessage())
                .isEqualTo("Missing index.html at the archive root. Place index.html at the top level of the ZIP.");
        Website nestedSite = websiteRepository.findById(missingIndex.path("websiteId").asLong()).orElseThrow();
        assertThat(nestedSite.getDeploymentStatus()).isEqualTo(DeploymentStatus.FAILED);
        assertThat(nestedSite.getStoragePath()).isNull();
        assertThat(Files.exists(storageService.websiteRoot("alice", "nested"))).isFalse();

        // ZIP Slip attempt.
        JsonNode traversal = uploadAccepted(aliceToken, "Traversal", "traversal", null, null,
                zip(text("index.html", "<h1>x</h1>"), text("../escape.html", "<h1>evil</h1>")));
        Deployment traversalFail = awaitTerminal(traversal.path("deploymentId").asLong());
        assertThat(traversalFail.getStatus()).isEqualTo(DeploymentStatus.FAILED);
        assertThat(traversalFail.getErrorMessage()).contains("Invalid file path in the archive").contains("traversal");
        assertThat(Files.exists(storageService.getRoot().resolve("escape.html"))).isFalse();
        assertThat(Files.exists(storageService.getRoot().resolve("alice/escape.html"))).isFalse();

        // Executable disguised with an image extension.
        JsonNode exe = uploadAccepted(aliceToken, "Exe", "exe", null, null,
                siteWith("<h1>x</h1>", bytes("logo.png", new byte[]{'M', 'Z', (byte) 0x90, 0, 3, 0})));
        Deployment exeFail = awaitTerminal(exe.path("deploymentId").asLong());
        assertThat(exeFail.getStatus()).isEqualTo(DeploymentStatus.FAILED);
        assertThat(exeFail.getErrorMessage()).contains("logo.png").contains("Windows PE");

        // Nested archive and script file.
        JsonNode nestedZip = uploadAccepted(aliceToken, "Nested Zip", "nested-zip", null, null,
                siteWith("<h1>x</h1>", text("bundle.zip", "PK")));
        assertThat(awaitTerminal(nestedZip.path("deploymentId").asLong()).getErrorMessage())
                .contains("nested archives are not allowed (.zip)");

        // Corrupt archive (valid .zip filename, garbage bytes).
        JsonNode corrupt = uploadAccepted(aliceToken, "Corrupt", "corrupt", null, null,
                "not a zip file at all".getBytes(StandardCharsets.UTF_8));
        Deployment corruptFail = awaitTerminal(corrupt.path("deploymentId").asLong());
        assertThat(corruptFail.getStatus()).isEqualTo(DeploymentStatus.FAILED);
        assertThat(corruptFail.getErrorMessage()).isEqualTo("The file is not a valid ZIP archive or it is corrupted.");

        // Failed uploads never leak internal details.
        for (Deployment deployment : deploymentRepository.findAll()) {
            assertThat(deployment.getErrorMessage()).doesNotContain("Exception").doesNotContain("java.");
        }
        // All failed websites report live=false and no active version.
        for (Website website : websiteRepository.findAll()) {
            mockMvc.perform(get("/api/websites/" + website.getId() + "/status")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.live").value(false))
                    .andExpect(jsonPath("$.data.status").value("FAILED"))
                    .andExpect(jsonPath("$.data.activeVersion").doesNotExist());
        }
    }

    @Test
    void uploadLargerThanConfiguredLimitIsRejectedWith413() throws Exception {
        byte[] tooLarge = new byte[10 * 1024 * 1024 + 1];
        MvcResult result = upload(aliceToken, "Too Big", null, null, null, "big.zip", tooLarge);
        assertError(result, 413, "PAYLOAD_TOO_LARGE");
        assertThat(websiteRepository.count()).isZero();
        assertThat(deploymentRepository.count()).isZero();
    }

    @Test
    void interruptedDeploymentsAreMarkedFailedByRecovery() throws Exception {
        JsonNode published = uploadAccepted(aliceToken, "Stable", "stable", null, null, ZipTestSupport.simpleSite());
        awaitTerminal(published.path("deploymentId").asLong());

        Website stable = websiteRepository.findById(published.path("websiteId").asLong()).orElseThrow();
        Website stale = websiteRepository.saveAndFlush(
                new Website(stable.getUser(), "Stale Site", "stale-site", null, DeploymentStatus.EXTRACTING));
        Deployment interrupted = new Deployment(stale, 1);
        interrupted.setStatus(DeploymentStatus.EXTRACTING);
        deploymentRepository.saveAndFlush(interrupted);
        Deployment latest = new Deployment(stale, 2);
        latest.setStatus(DeploymentStatus.VALIDATING);
        deploymentRepository.saveAndFlush(latest);

        int recovered = deploymentStateService.recoverInterrupted();

        assertThat(recovered).isGreaterThanOrEqualTo(2);
        Deployment first = deploymentRepository.findById(interrupted.getId()).orElseThrow();
        assertThat(first.getStatus()).isEqualTo(DeploymentStatus.FAILED);
        assertThat(first.getErrorMessage()).isEqualTo(DeploymentStateService.INTERRUPTED_MESSAGE);
        assertThat(deploymentRepository.findById(latest.getId()).orElseThrow().getStatus())
                .isEqualTo(DeploymentStatus.FAILED);
        Website reloadedStale = websiteRepository.findById(stale.getId()).orElseThrow();
        assertThat(reloadedStale.getDeploymentStatus()).isEqualTo(DeploymentStatus.FAILED);
        assertThat(reloadedStale.getStoragePath()).isNull();

        // The already published website was not touched by recovery.
        Website reloadedStable = websiteRepository.findById(stable.getId()).orElseThrow();
        assertThat(reloadedStable.getDeploymentStatus()).isEqualTo(DeploymentStatus.PUBLISHED);
        assertThat(reloadedStable.getStoragePath()).isEqualTo("alice/stable/releases/v1");
        assertThat(deploymentRepository.findById(published.path("deploymentId").asLong()).orElseThrow().getStatus())
                .isEqualTo(DeploymentStatus.PUBLISHED);

        // Running recovery again is a no-op.
        assertThat(deploymentStateService.recoverInterrupted()).isZero();
    }
}
