package com.zeno.hosting;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zeno.config.HostingProperties;
import com.zeno.entity.Deployment;
import com.zeno.entity.DeploymentStatus;
import com.zeno.entity.User;
import com.zeno.entity.Website;
import com.zeno.repository.DeploymentRepository;
import com.zeno.repository.UserRepository;
import com.zeno.repository.WebsiteRepository;
import com.zeno.service.HostingService;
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
import org.springframework.security.web.firewall.RequestRejectedException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class HostingIntegrationTest {

    private static final String PASSWORD = "Str0ng!Pass1";
    private static final byte[] PNG_BYTES = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3, 4};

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
    private HostingService hostingService;

    private String aliceToken;

    @BeforeEach
    void setUp() throws Exception {
        deploymentRepository.deleteAllInBatch();
        websiteRepository.deleteAllInBatch();
        userRepository.deleteAll();
        storageService.cleanStaging();
        deleteStorageUser("alice");
        deleteStorageUser("bob");

        MvcResult result = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fullName", "Alice Anderson", "username", "alice",
                                "email", "alice@example.com", "password", PASSWORD))))
                .andExpect(status().isCreated())
                .andReturn();
        aliceToken = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data").path("accessToken").asText();
    }

    @AfterEach
    void tearDown() {
        storageService.cleanStaging();
        deleteStorageUser("alice");
        deleteStorageUser("bob");
    }

    // ---------------------------------------------------------------- helpers

    private void deleteStorageUser(String username) {
        Path userDir = storageService.getRoot().resolve(username);
        if (Files.exists(userDir)) {
            storageService.deleteRecursively(userDir);
        }
    }

    private Website publishedWebsite(String ownerUsername, String name, String slug, String entryFile) {
        User user = userRepository.findByUsername(ownerUsername).orElseThrow();
        Website website = new Website(user, name, slug, null, DeploymentStatus.PUBLISHED);
        website.setStoragePath(ownerUsername + "/" + slug + "/releases/v1");
        website.setEntryFile(entryFile);
        return websiteRepository.saveAndFlush(website);
    }

    private Path releaseDir(String username, String slug, int version) {
        return storageService.releaseDirectory(username, slug, version);
    }

    private void writeFile(Path dir, String relative, String content) throws Exception {
        Path file = dir.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }

    private void writeBytes(Path dir, String relative, byte[] content) throws Exception {
        Path file = dir.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.write(file, content);
    }

    private Deployment awaitTerminal(Long deploymentId) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 15_000;
        while (System.currentTimeMillis() < deadline) {
            Deployment deployment = deploymentRepository.findById(deploymentId).orElseThrow();
            if (deployment.getStatus().isTerminal()) {
                return deployment;
            }
            Thread.sleep(25);
        }
        throw new AssertionError("Deployment " + deploymentId + " did not finish in time");
    }

    /**
     * Asserts that a hostile request is never served. Depending on the path it
     * is either rejected by Spring Security's StrictHttpFirewall (exception),
     * answered with 400/403/404, or simply not found inside the release.
     */
    private void assertNotServed(String rawUri) throws Exception {
        try {
            MvcResult result = mockMvc.perform(get(URI.create(rawUri))).andReturn();
            int status = result.getResponse().getStatus();
            assertThat(status).as("GET %s", rawUri).isIn(400, 403, 404);
            String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertThat(body).doesNotContain("TOP SECRET").doesNotContain("ROOT SECRET").doesNotContain("USER SECRET");
        } catch (Exception ex) {
            Throwable cause = ex;
            boolean rejected = false;
            while (cause != null) {
                if (cause instanceof RequestRejectedException) {
                    rejected = true;
                    break;
                }
                cause = cause.getCause();
            }
            if (!rejected) {
                throw ex;
            }
        }
    }

    // ------------------------------------------------------------------ tests

    @Test
    void uploadedSiteIsServedPubliclyWithContentTypesAndSecurityHeaders() throws Exception {
        MvcResult upload = mockMvc.perform(multipart("/api/websites/upload")
                        .file(new MockMultipartFile("file", "site.zip", "application/zip", ZipTestSupport.simpleSite()))
                        .param("projectName", "My Portfolio")
                        .param("projectSlug", "portfolio")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isAccepted())
                .andReturn();
        JsonNode accepted = objectMapper.readTree(upload.getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data");
        assertThat(awaitTerminal(accepted.path("deploymentId").asLong()).getStatus())
                .isEqualTo(DeploymentStatus.PUBLISHED);

        // No trailing slash -> permanent-style redirect to the directory URL.
        mockMvc.perform(get("/sites/alice/portfolio"))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("/sites/alice/portfolio/"));

        // Root serves index.html with all hardening headers (no authentication required).
        mockMvc.perform(get("/sites/alice/portfolio/"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("text/html;charset=UTF-8"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Hello Zeno")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("<link rel=\"stylesheet\" href=\"css/style.css\">")))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Referrer-Policy", "no-referrer"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Content-Security-Policy", HostingProperties.DEFAULT_CSP))
                .andExpect(header().string("Cross-Origin-Resource-Policy", "same-origin"))
                .andExpect(header().string("Permissions-Policy", "camera=(), microphone=(), geolocation=()"))
                .andExpect(header().string("Cache-Control", "no-cache"));

        mockMvc.perform(get("/sites/alice/portfolio/css/style.css"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("text/css;charset=UTF-8"))
                .andExpect(content().string("body { color: #0f172a; }"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));

        mockMvc.perform(get("/sites/alice/portfolio/js/app.js"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("text/javascript;charset=UTF-8"))
                .andExpect(content().string("console.log('zeno');"));

        mockMvc.perform(get("/sites/alice/portfolio/assets/logo.png"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/png"))
                .andExpect(content().bytes(PNG_BYTES));

        // Query strings do not affect resolution of the entry document.
        mockMvc.perform(get("/sites/alice/portfolio/?utm_source=test"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("text/html;charset=UTF-8"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Hello Zeno")));
    }

    @Test
    void servesNestedPathsDirectoryIndexesSpacesAndOctetStream() throws Exception {
        publishedWebsite("alice", "Spaces", "spaces", "index.html");
        Path release = releaseDir("alice", "spaces", 1);
        writeFile(release, "index.html", "<h1>Spaces Home</h1>");
        writeFile(release, "about.html", "<h1>About</h1>");
        writeFile(release, "files/my page.html", "<h1>Spaced File</h1>");
        writeFile(release, "files/naïve résumé.txt", "accents");
        writeFile(release, "docs/index.html", "<h1>Docs Index</h1>");
        writeFile(release, "docs/guide/intro.html", "<h1>Intro</h1>");
        writeBytes(release, "gallery/photo.png", PNG_BYTES);
        writeBytes(release, "data.bin", new byte[]{1, 2, 3, 4, 5});
        writeFile(release, "assets/site.webmanifest", "{\"name\":\"Spaces\"}");
        writeFile(release, "docs/notes.json", "{\"ok\":true}");
        writeFile(release, "docs/logo.svg", "<svg xmlns=\"http://www.w3.org/2000/svg\"></svg>");

        mockMvc.perform(get("/sites/alice/spaces/"))
                .andExpect(status().isOk())
                .andExpect(content().string("<h1>Spaces Home</h1>"));
        mockMvc.perform(get("/sites/alice/spaces/about.html"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("text/html;charset=UTF-8"))
                .andExpect(content().string("<h1>About</h1>"));

        // Directory index inside a sub-directory, with and without trailing slash.
        mockMvc.perform(get("/sites/alice/spaces/docs/"))
                .andExpect(status().isOk())
                .andExpect(content().string("<h1>Docs Index</h1>"));
        mockMvc.perform(get("/sites/alice/spaces/docs"))
                .andExpect(status().isOk())
                .andExpect(content().string("<h1>Docs Index</h1>"));
        mockMvc.perform(get("/sites/alice/spaces/docs/guide/intro.html"))
                .andExpect(status().isOk())
                .andExpect(content().string("<h1>Intro</h1>"));

        // A directory without an index document is not listed -> 404.
        mockMvc.perform(get("/sites/alice/spaces/gallery/"))
                .andExpect(status().isNotFound())
                .andExpect(content().string(""));
        mockMvc.perform(get("/sites/alice/spaces/gallery/photo.png"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/png"))
                .andExpect(content().bytes(PNG_BYTES));

        // Percent-encoded space and non-ASCII file names.
        mockMvc.perform(get(URI.create("/sites/alice/spaces/files/my%20page.html")))
                .andExpect(status().isOk())
                .andExpect(content().contentType("text/html;charset=UTF-8"))
                .andExpect(content().string("<h1>Spaced File</h1>"));
        mockMvc.perform(get(URI.create("/sites/alice/spaces/files/na%C3%AFve%20r%C3%A9sum%C3%A9.txt")))
                .andExpect(status().isOk())
                .andExpect(content().contentType("text/plain;charset=UTF-8"))
                .andExpect(content().string("accents"));

        // Explicit MIME allow-list.
        mockMvc.perform(get("/sites/alice/spaces/data.bin"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/octet-stream"));
        mockMvc.perform(get("/sites/alice/spaces/assets/site.webmanifest"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/manifest+json;charset=UTF-8"));
        mockMvc.perform(get("/sites/alice/spaces/docs/notes.json"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/json;charset=UTF-8"));
        mockMvc.perform(get("/sites/alice/spaces/docs/logo.svg"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/svg+xml"));

        // Existing file referenced as a directory is not served.
        mockMvc.perform(get("/sites/alice/spaces/about.html/"))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/sites/alice/spaces/missing.html"))
                .andExpect(status().isNotFound())
                .andExpect(content().string(""));
    }

    @Test
    void customEntryFileNameIsUsedForTheRootDocument() throws Exception {
        Website website = publishedWebsite("alice", "Upper", "upper", "Index.HTML");
        Path release = releaseDir("alice", "upper", 1);
        writeFile(release, "Index.HTML", "<h1>Upper Index</h1>");
        writeFile(release, "sub/INDEX.html", "<h1>Sub Index</h1>");

        mockMvc.perform(get("/sites/alice/upper/"))
                .andExpect(status().isOk())
                .andExpect(content().string("<h1>Upper Index</h1>"));
        mockMvc.perform(get("/sites/alice/upper"))
                .andExpect(status().isFound())
                .andExpect(redirectedUrl("/sites/alice/upper/"));
        mockMvc.perform(get("/sites/alice/upper/sub/"))
                .andExpect(status().isOk())
                .andExpect(content().string("<h1>Sub Index</h1>"));
        assertThat(website.getId()).isNotNull();
    }

    @Test
    void unpublishedUnknownAndDeletedSitesReturn404AndFailedRedeployKeepsOldReleaseLive() throws Exception {
        // Unknown site.
        mockMvc.perform(get("/sites/nobody/unknown/"))
                .andExpect(status().isNotFound())
                .andExpect(content().string(""));

        // Website that has never been published (no storagePath yet).
        User alice = userRepository.findByUsername("alice").orElseThrow();
        Website pending = websiteRepository.saveAndFlush(
                new Website(alice, "Pending", "pending", null, DeploymentStatus.VALIDATING));
        mockMvc.perform(get("/sites/alice/pending/"))
                .andExpect(status().isNotFound());
        assertThat(pending.getId()).isNotNull();

        // Published website whose files disappeared from disk.
        publishedWebsite("alice", "Ghost", "ghost", "index.html");
        mockMvc.perform(get("/sites/alice/ghost/"))
                .andExpect(status().isNotFound());

        // Failed re-deployment: website status is FAILED but the old release stays live.
        Website site = publishedWebsite("alice", "Live", "live", "index.html");
        Path v1 = releaseDir("alice", "live", 1);
        writeFile(v1, "index.html", "<h1>Still Live v1</h1>");
        Deployment d1 = new Deployment(site, 1);
        d1.setStatus(DeploymentStatus.PUBLISHED);
        deploymentRepository.saveAndFlush(d1);
        Deployment d2 = new Deployment(site, 2);
        d2.setStatus(DeploymentStatus.FAILED);
        d2.setErrorMessage("Missing index.html at the archive root.");
        deploymentRepository.saveAndFlush(d2);
        site.setDeploymentStatus(DeploymentStatus.FAILED);
        websiteRepository.saveAndFlush(site);

        mockMvc.perform(get("/sites/alice/live/"))
                .andExpect(status().isOk())
                .andExpect(content().string("<h1>Still Live v1</h1>"));

        // Only GET/HEAD-like read access is public: writes are never allowed on /sites/**.
        MvcResult postResult = mockMvc.perform(post("/sites/alice/live/")).andReturn();
        assertThat(postResult.getResponse().getStatus()).isIn(401, 403, 405);
        assertThat(Files.exists(v1.resolve("index.html"))).isTrue();

        // Deleting the website removes its files and the hosting URL stops working.
        mockMvc.perform(delete("/api/websites/" + site.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + aliceToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/sites/alice/live/"))
                .andExpect(status().isNotFound());
        assertThat(Files.exists(storageService.websiteRoot("alice", "live"))).isFalse();
    }

    @Test
    void traversalAndHostilePathsNeverEscapeTheReleaseDirectory() throws Exception {
        publishedWebsite("alice", "Spaces", "spaces", "index.html");
        Path userWebsiteRoot = storageService.websiteRoot("alice", "spaces");
        Path release = releaseDir("alice", "spaces", 1);
        writeFile(release, "index.html", "<h1>Home</h1>");
        writeFile(release, "css/site.css", "body{}");
        // Secrets outside the active release but inside the storage root.
        writeFile(userWebsiteRoot, "secret.txt", "TOP SECRET website root");
        writeFile(storageService.getRoot().resolve("alice"), "secret-user.txt", "USER SECRET");
        writeFile(storageService.getRoot(), "secret-root.txt", "ROOT SECRET");
        writeFile(releaseDir("alice", "spaces", 2), "old.txt", "TOP SECRET other release");

        // HTTP-level attacks: blocked by the firewall, rejected as 4xx, or simply not found.
        String[] hostileUris = {
                "/sites/alice/spaces/../secret.txt",
                "/sites/alice/spaces/%2e%2e/secret.txt",
                "/sites/alice/spaces/%2e%2e%2fsecret.txt",
                "/sites/alice/spaces/..%2fsecret.txt",
                "/sites/alice/spaces/%2e%2e%2f%2e%2e%2fsecret-user.txt",
                "/sites/alice/spaces/..%5csecret.txt",
                "/sites/alice/spaces/..%5c..%5csecret-user.txt",
                "/sites/alice/spaces/%252e%252e/secret.txt",
                "/sites/alice/spaces//secret.txt",
                "/sites/alice/spaces/css/../../secret.txt",
                "/sites/alice/spaces/css/%2e%2e/%2e%2e/secret.txt",
                "/sites/alice/spaces/C:/Windows/win.ini",
                "/sites/alice/spaces/%2fetc%2fpasswd",
                "/sites/alice/spaces/..%2f..%2f..%2fsecret-root.txt",
                "/sites/alice/spaces/../../spaces/secret.txt",
                "/sites/alice/spaces/%2e%2e/releases/v2/old.txt",
                "/sites/alice/spaces/./index.html",
                "/sites/alice/spaces/index.html%00.png"
        };
        for (String uri : hostileUris) {
            assertNotServed(uri);
        }

        // Service-level checks (independent of the HTTP firewall): every hostile path resolves to empty.
        String[] hostilePaths = {
                "../secret.txt", "css/../../secret.txt", "..\\secret.txt", "/../secret.txt",
                "..", ".", "css/./site.css", "css//site.css", "C:/Windows/win.ini", "a:b",
                "../releases/v2/old.txt", "index.html\u0000.png", "css/site.css\u0000"
        };
        for (String candidate : hostilePaths) {
            assertThat(hostingService.resolve("alice", "spaces", candidate))
                    .as("resolve(%s)", candidate)
                    .isEmpty();
        }
        // Absolute-looking path is treated as relative inside the release (not found).
        assertThat(hostingService.resolve("alice", "spaces", "/etc/passwd")).isEmpty();
        // Encoded traversal that is not decoded by the service stays a literal file name (not found).
        assertThat(hostingService.resolve("alice", "spaces", "%2e%2e/secret.txt")).isEmpty();

        // Legitimate files are still served after all the hostile attempts.
        mockMvc.perform(get("/sites/alice/spaces/"))
                .andExpect(status().isOk())
                .andExpect(content().string("<h1>Home</h1>"));
        mockMvc.perform(get("/sites/alice/spaces/css/site.css"))
                .andExpect(status().isOk())
                .andExpect(content().string("body{}"));

        // Even the raw controller path cannot fetch the website-level secret via a duplicate slash encoding.
        assertNotServed("/sites/alice/spaces/css/..%2f..%2fsecret.txt");
    }

    @Test
    void unknownHttpMethodsAndMissingSlugAreHandledSafely() throws Exception {
        mockMvc.perform(get("/sites/alice"))
                .andExpect(status().isNotFound());
        // Whitespace-only / unescaped hostile encodings are rejected (firewall 400 or plain 404).
        assertNotServed("/sites/alice/spaces/%20/");
        assertNotServed("/sites/alice/spaces/%2e%2e%5csecret.txt");
    }
}
