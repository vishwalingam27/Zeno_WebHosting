package com.zeno.controller;

import com.zeno.dto.common.ApiResponse;
import com.zeno.dto.website.UploadResponse;
import com.zeno.security.AuthPrincipal;
import com.zeno.service.UploadService;
import com.zeno.util.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * ZIP upload endpoint. Returns {@code 202 Accepted} immediately; validation,
 * extraction and publishing happen asynchronously and are observed through
 * {@code GET /api/websites/{id}/status}.
 *
 * <p>Without {@code websiteId} a new website is created from
 * {@code projectName}, optional {@code projectSlug} and {@code description}.
 * With {@code websiteId} a new version of the caller's existing website is
 * deployed (metadata fields are ignored; use {@code PUT /api/websites/{id}}).</p>
 */
@RestController
@RequestMapping("/api/websites")
public class UploadController {

    private final UploadService uploadService;

    public UploadController(UploadService uploadService) {
        this.uploadService = uploadService;
    }

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<UploadResponse>> upload(
            @AuthenticationPrincipal AuthPrincipal principal,
            @RequestParam(value = "file", required = false) MultipartFile file,
            @RequestParam(value = "projectName", required = false) String projectName,
            @RequestParam(value = "projectSlug", required = false) String projectSlug,
            @RequestParam(value = "description", required = false) String description,
            @RequestParam(value = "websiteId", required = false) Long websiteId,
            HttpServletRequest httpRequest) {
        UploadResponse response = uploadService.upload(principal, file, projectName, projectSlug,
                description, websiteId, ClientIpResolver.resolve(httpRequest));
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(ApiResponse.ok("Upload accepted. The website is being processed.", response));
    }
}
