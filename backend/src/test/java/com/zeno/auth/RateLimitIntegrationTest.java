package com.zeno.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;

import com.zeno.support.ZipTestSupport;
import org.springframework.mock.web.MockMultipartFile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "app.rate-limit.enabled=true",
        "app.rate-limit.auth-requests-per-minute=3",
        "app.rate-limit.upload-requests-per-minute=1"
})
class RateLimitIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private com.zeno.repository.DeploymentRepository deploymentRepository;

    @Autowired
    private com.zeno.repository.WebsiteRepository websiteRepository;

    @Autowired
    private com.zeno.repository.UserRepository userRepository;

    @Autowired
    private com.zeno.storage.StorageService storageService;

    @Test
    void authEndpointsShareSlidingWindowLimitPerIp() throws Exception {
        for (int attempt = 1; attempt <= 3; attempt++) {
            mockMvc.perform(post("/api/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(
                                    Map.of("identifier", "nobody@example.com", "password", "Wr0ng!Pass1"))))
                    .andExpect(status().isUnauthorized());
        }

        // Fourth auth request within the window is rejected before reaching the controller.
        MvcResult limited = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("identifier", "nobody@example.com", "password", "Wr0ng!Pass1"))))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("RATE_LIMIT_EXCEEDED"))
                .andExpect(jsonPath("$.path").value("/api/auth/login"))
                .andReturn();

        long retryAfter = Long.parseLong(limited.getResponse().getHeader(HttpHeaders.RETRY_AFTER));
        assertThat(retryAfter).isBetween(1L, 60L);

        // Registration shares the same "auth" bucket for the same client IP.
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fullName", "Jane Doe",
                                "username", "jane_doe",
                                "email", "jane@example.com",
                                "password", "Str0ng!Pass1"))))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMIT_EXCEEDED"));

        // Other endpoints are not affected by the auth bucket.
        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void uploadEndpointUsesItsOwnPerIpBucket() throws Exception {
        // Distinct client IP so this test does not share buckets with the auth test above.
        String ip = "10.0.0.9";
        MvcResult registered = mockMvc.perform(post("/api/auth/register")
                        .with(request -> {
                            request.setRemoteAddr(ip);
                            return request;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fullName", "Upload Tester",
                                "username", "upload_tester",
                                "email", "upload.tester@example.com",
                                "password", "Str0ng!Pass1"))))
                .andExpect(status().isCreated())
                .andReturn();
        String token = objectMapper.readTree(registered.getResponse().getContentAsString())
                .path("data").path("accessToken").asText();

        // First upload within the window is accepted (limit = 1).
        MvcResult accepted = mockMvc.perform(multipart("/api/websites/upload")
                        .file(new MockMultipartFile("file", "site.zip", "application/zip", ZipTestSupport.simpleSite()))
                        .param("projectName", "Rate Limited Site")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .with(request -> {
                            request.setRemoteAddr(ip);
                            return request;
                        }))
                .andExpect(status().isAccepted())
                .andReturn();
        long deploymentId = objectMapper.readTree(accepted.getResponse().getContentAsString())
                .path("data").path("deploymentId").asLong();
        // Let the asynchronous pipeline finish before the test exits.
        long deadline = System.currentTimeMillis() + 15_000;
        while (System.currentTimeMillis() < deadline) {
            com.zeno.entity.DeploymentStatus status = deploymentRepository.findById(deploymentId)
                    .map(com.zeno.entity.Deployment::getStatus).orElse(null);
            if (status != null && status.isTerminal()) {
                break;
            }
            Thread.sleep(25);
        }
        assertThat(deploymentRepository.findById(deploymentId).orElseThrow().getStatus())
                .isEqualTo(com.zeno.entity.DeploymentStatus.PUBLISHED);

        // Second upload from the same IP is rejected with 429 and Retry-After.
        MvcResult limited = mockMvc.perform(multipart("/api/websites/upload")
                        .file(new MockMultipartFile("file", "site.zip", "application/zip", ZipTestSupport.simpleSite()))
                        .param("projectName", "Another Site")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .with(request -> {
                            request.setRemoteAddr(ip);
                            return request;
                        }))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                .andExpect(jsonPath("$.code").value("RATE_LIMIT_EXCEEDED"))
                .andExpect(jsonPath("$.path").value("/api/websites/upload"))
                .andReturn();
        assertThat(Long.parseLong(limited.getResponse().getHeader(HttpHeaders.RETRY_AFTER))).isBetween(1L, 60L);

        // Non-upload API calls from the same IP are not blocked by the upload bucket.
        mockMvc.perform(get("/api/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .with(request -> {
                            request.setRemoteAddr(ip);
                            return request;
                        }))
                .andExpect(status().isOk());

        // Clean up database rows and stored files so other test classes sharing the
        // H2 database and test storage root start empty.
        deploymentRepository.deleteAllInBatch();
        websiteRepository.deleteAllInBatch();
        userRepository.deleteAll();
        storageService.deleteRecursively(storageService.getRoot().resolve("upload_tester"));
        storageService.cleanStaging();
    }
}
