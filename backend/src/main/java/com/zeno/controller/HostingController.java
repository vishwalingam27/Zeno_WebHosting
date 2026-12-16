package com.zeno.controller;

import com.zeno.config.HostingProperties;
import com.zeno.service.HostingService;
import com.zeno.service.HostingService.HostedFile;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.Optional;

/**
 * Public, read-only static hosting endpoint: {@code /sites/{username}/{slug}/...}.
 * Controllers are the only code that reads uploaded content; Spring's default
 * static resource handler is never pointed at the storage directory.
 *
 * <p>Hardening headers are written directly on the servlet response so they
 * replace (rather than duplicate) the defaults added by Spring Security.</p>
 */
@RestController
public class HostingController {

    private final HostingService hostingService;
    private final HostingProperties hostingProperties;

    public HostingController(HostingService hostingService, HostingProperties hostingProperties) {
        this.hostingService = hostingService;
        this.hostingProperties = hostingProperties;
    }

    @GetMapping("/sites/{username}/{projectSlug}")
    public ResponseEntity<Void> redirectToRoot(@PathVariable String username, @PathVariable String projectSlug) {
        return ResponseEntity.status(HttpStatus.FOUND)
                .location(URI.create("/sites/" + username + "/" + projectSlug + "/"))
                .build();
    }

    @GetMapping("/sites/{username}/{projectSlug}/{*path}")
    public ResponseEntity<Resource> serve(@PathVariable String username, @PathVariable String projectSlug,
                                          @PathVariable(required = false) String path,
                                          HttpServletResponse response) {
        Optional<HostedFile> found = hostingService.resolve(username, projectSlug, path);
        if (found.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        HostedFile file = found.get();
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Referrer-Policy", "no-referrer");
        response.setHeader("X-Frame-Options", "DENY");
        response.setHeader("Content-Security-Policy", hostingProperties.csp());
        response.setHeader("Cross-Origin-Resource-Policy", "same-origin");
        response.setHeader("Permissions-Policy", "camera=(), microphone=(), geolocation=()");
        response.setHeader("Cache-Control", "no-cache");
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.contentType()))
                .body(new FileSystemResource(file.path()));
    }
}
