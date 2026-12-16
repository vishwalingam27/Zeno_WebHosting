package com.zeno;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * Smoke test proving that the Spring application context starts with the
 * Phase 1 infrastructure (web, security, JPA, validation, test profile).
 */
@SpringBootTest
@ActiveProfiles("test")
class ZenoApplicationTests {

    @Test
    void contextLoads() {
        // Fails if any auto-configuration or bean wiring is broken.
    }
}
