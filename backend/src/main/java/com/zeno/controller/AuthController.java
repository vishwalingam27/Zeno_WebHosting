package com.zeno.controller;

import com.zeno.dto.auth.AuthResponse;
import com.zeno.dto.auth.ChangePasswordRequest;
import com.zeno.dto.auth.LoginRequest;
import com.zeno.dto.auth.RegisterRequest;
import com.zeno.dto.auth.UserResponse;
import com.zeno.dto.common.ApiResponse;
import com.zeno.exception.ErrorCodes;
import com.zeno.exception.UnauthorizedException;
import com.zeno.security.AuthPrincipal;
import com.zeno.security.JwtService;
import com.zeno.service.AuthService;
import com.zeno.util.ClientIpResolver;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Authentication endpoints: register, login, logout, profile and password change.
 * Ownership always comes from the verified JWT principal, never from request data.
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private static final String BEARER_SCHEME = "Bearer ";

    private final AuthService authService;
    private final JwtService jwtService;

    public AuthController(AuthService authService, JwtService jwtService) {
        this.authService = authService;
        this.jwtService = jwtService;
    }

    @PostMapping("/register")
    public ResponseEntity<ApiResponse<AuthResponse>> register(@Valid @RequestBody RegisterRequest request,
                                                              HttpServletRequest httpRequest) {
        AuthResponse response = authService.register(request, ClientIpResolver.resolve(httpRequest));
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Account created successfully.", response));
    }

    @PostMapping("/login")
    public ApiResponse<AuthResponse> login(@Valid @RequestBody LoginRequest request,
                                           HttpServletRequest httpRequest) {
        AuthResponse response = authService.login(request, ClientIpResolver.resolve(httpRequest));
        return ApiResponse.ok("Signed in successfully.", response);
    }

    @PostMapping("/logout")
    public ApiResponse<Void> logout(@AuthenticationPrincipal AuthPrincipal principal,
                                    @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
                                    HttpServletRequest httpRequest) {
        JwtService.ParsedToken token = parseBearerToken(authorization);
        authService.logout(principal, token.jti(), token.expiresAt(), ClientIpResolver.resolve(httpRequest));
        return ApiResponse.ok("Signed out successfully.");
    }

    @GetMapping("/me")
    public ApiResponse<UserResponse> me(@AuthenticationPrincipal AuthPrincipal principal) {
        return ApiResponse.ok("Profile retrieved.", authService.currentUser(principal));
    }

    @PutMapping("/change-password")
    public ApiResponse<Void> changePassword(@AuthenticationPrincipal AuthPrincipal principal,
                                            @Valid @RequestBody ChangePasswordRequest request,
                                            HttpServletRequest httpRequest) {
        authService.changePassword(principal, request, ClientIpResolver.resolve(httpRequest));
        return ApiResponse.ok("Password changed successfully. Please sign in again.");
    }

    private JwtService.ParsedToken parseBearerToken(String authorization) {
        if (authorization == null || !authorization.regionMatches(true, 0, BEARER_SCHEME, 0, BEARER_SCHEME.length())) {
            throw new UnauthorizedException(ErrorCodes.UNAUTHENTICATED,
                    "Authentication is required to access this resource.");
        }
        try {
            return jwtService.parseToken(authorization.substring(BEARER_SCHEME.length()).trim());
        } catch (JwtException | IllegalArgumentException ex) {
            throw new UnauthorizedException(ErrorCodes.UNAUTHENTICATED,
                    "Authentication is required to access this resource.");
        }
    }
}
