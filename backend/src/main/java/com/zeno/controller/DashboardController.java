package com.zeno.controller;

import com.zeno.dto.common.ApiResponse;
import com.zeno.dto.dashboard.DashboardResponse;
import com.zeno.security.AuthPrincipal;
import com.zeno.service.WebsiteService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Aggregated overview for the signed-in user's dashboard.
 */
@RestController
@RequestMapping("/api/dashboard")
public class DashboardController {

    private final WebsiteService websiteService;

    public DashboardController(WebsiteService websiteService) {
        this.websiteService = websiteService;
    }

    @GetMapping
    public ApiResponse<DashboardResponse> dashboard(@AuthenticationPrincipal AuthPrincipal principal) {
        return ApiResponse.ok("Dashboard retrieved.", websiteService.getDashboard(principal));
    }
}
