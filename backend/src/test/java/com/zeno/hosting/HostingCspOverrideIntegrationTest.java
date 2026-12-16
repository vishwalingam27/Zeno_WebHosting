package com.zeno.hosting;

import com.zeno.entity.DeploymentStatus;
import com.zeno.entity.User;
import com.zeno.entity.Website;
import com.zeno.repository.DeploymentRepository;
import com.zeno.repository.UserRepository;
import com.zeno.repository.WebsiteRepository;
import com.zeno.storage.StorageService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Verifies that {@code app.hosting.csp} (env {@code ZENO_HOSTED_CSP}) overrides
 * the default hosted-site Content-Security-Policy.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = "app.hosting.csp=default-src 'none'; frame-ancestors 'none'")
class HostingCspOverrideIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private WebsiteRepository websiteRepository;

    @Autowired
    private DeploymentRepository deploymentRepository;

    @Autowired
    private StorageService storageService;

    @AfterEach
    void tearDown() {
        Path userDir = storageService.getRoot().resolve("carol");
        if (Files.exists(userDir)) {
            storageService.deleteRecursively(userDir);
        }
    }

    @Test
    void configuredCspIsSentWithHostedFiles() throws Exception {
        deploymentRepository.deleteAllInBatch();
        websiteRepository.deleteAllInBatch();
        userRepository.deleteAll();

        User carol = userRepository.saveAndFlush(new User("carol", "Carol Clark", "carol@example.com",
                "not-a-real-hash", com.zeno.entity.UserRole.USER));
        Website website = new Website(carol, "Carol Site", "carol-site", null, DeploymentStatus.PUBLISHED);
        website.setStoragePath("carol/carol-site/releases/v1");
        website.setEntryFile("index.html");
        websiteRepository.saveAndFlush(website);

        Path release = storageService.releaseDirectory("carol", "carol-site", 1);
        Files.createDirectories(release);
        Files.writeString(release.resolve("index.html"), "<h1>Carol</h1>");

        mockMvc.perform(get("/sites/carol/carol-site/"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));
    }
}
