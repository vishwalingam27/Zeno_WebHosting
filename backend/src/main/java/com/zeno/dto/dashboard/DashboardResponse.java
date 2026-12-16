package com.zeno.dto.dashboard;

import java.util.List;

/**
 * Aggregated numbers and recent deployments shown on the dashboard.
 */
public record DashboardResponse(
        long totalWebsites,
        long publishedWebsites,
        long failedWebsites,
        long inProgressWebsites,
        List<ActivityItemResponse> recentDeployments
) {
}
