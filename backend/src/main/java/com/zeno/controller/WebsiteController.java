package com.zeno.controller;

import com.zeno.dto.common.ApiResponse;
import com.zeno.dto.common.PageResponse;
import com.zeno.dto.website.DeploymentResponse;
import com.zeno.dto.website.UpdateWebsiteRequest;
import com.zeno.dto.website.WebsiteResponse;
import com.zeno.dto.website.WebsiteStatusResponse;
import com.zeno.security.AuthPrincipal;
import com.zeno.service.WebsiteService;
import com.zeno.util.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Website management endpoints. The owner is always the authenticated principal.
 */
@RestController
@RequestMapping("/api/websites")
public class WebsiteController {

    private final WebsiteService websiteService;

    public WebsiteController(WebsiteService websiteService) {
        this.websiteService = websiteService;
    }

    @GetMapping
    public ApiResponse<PageResponse<WebsiteResponse>> list(
            @AuthenticationPrincipal AuthPrincipal principal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String sort) {
        int pageSize = size == null ? WebsiteService.DEFAULT_PAGE_SIZE : size;
        return ApiResponse.ok("Websites retrieved.",
                websiteService.listWebsites(principal, page, pageSize, search, status, sort));
    }

    @GetMapping("/{id}")
    public ApiResponse<WebsiteResponse> get(@AuthenticationPrincipal AuthPrincipal principal,
                                            @PathVariable Long id) {
        return ApiResponse.ok("Website retrieved.", websiteService.getWebsite(principal, id));
    }

    @PutMapping("/{id}")
    public ApiResponse<WebsiteResponse> update(@AuthenticationPrincipal AuthPrincipal principal,
                                               @PathVariable Long id,
                                               @Valid @RequestBody UpdateWebsiteRequest request,
                                               HttpServletRequest httpRequest) {
        return ApiResponse.ok("Website updated.",
                websiteService.updateWebsite(principal, id, request, ClientIpResolver.resolve(httpRequest)));
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@AuthenticationPrincipal AuthPrincipal principal,
                                    @PathVariable Long id,
                                    HttpServletRequest httpRequest) {
        websiteService.deleteWebsite(principal, id, ClientIpResolver.resolve(httpRequest));
        return ApiResponse.ok("Website deleted successfully.");
    }

    @GetMapping("/{id}/deployments")
    public ApiResponse<List<DeploymentResponse>> deployments(@AuthenticationPrincipal AuthPrincipal principal,
                                                             @PathVariable Long id) {
        return ApiResponse.ok("Deployments retrieved.", websiteService.listDeployments(principal, id));
    }

    @GetMapping("/{id}/status")
    public ApiResponse<WebsiteStatusResponse> status(@AuthenticationPrincipal AuthPrincipal principal,
                                                     @PathVariable Long id) {
        return ApiResponse.ok("Deployment status retrieved.", websiteService.getStatus(principal, id));
    }
}
