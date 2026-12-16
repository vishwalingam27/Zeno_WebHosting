package com.zeno.controller;

import com.zeno.dto.auth.UserResponse;
import com.zeno.dto.common.ApiResponse;
import com.zeno.dto.common.PageResponse;
import com.zeno.entity.User;
import com.zeno.repository.UserRepository;
import com.zeno.service.AuditService;
import com.zeno.util.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin-only endpoints. Access is enforced both by URL rule
 * ({@code /api/admin/**} requires ROLE_ADMIN) and by {@code @PreAuthorize}.
 */
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private static final int MAX_PAGE_SIZE = 100;

    private final UserRepository userRepository;
    private final AuditService auditService;

    public AdminController(UserRepository userRepository, AuditService auditService) {
        this.userRepository = userRepository;
        this.auditService = auditService;
    }

    @GetMapping("/users")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<PageResponse<UserResponse>> listUsers(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletRequest httpRequest) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(1, size), MAX_PAGE_SIZE);
        Page<User> users = userRepository.findAll(
                PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.ASC, "id")));
        auditService.adminUsersListed(ClientIpResolver.resolve(httpRequest), safePage, safeSize);
        return ApiResponse.ok("Users retrieved.", PageResponse.from(users, UserResponse::from));
    }
}
