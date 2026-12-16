package com.zeno.service;

import com.zeno.dto.auth.AuthResponse;
import com.zeno.dto.auth.ChangePasswordRequest;
import com.zeno.dto.auth.LoginRequest;
import com.zeno.dto.auth.RegisterRequest;
import com.zeno.dto.auth.UserResponse;
import com.zeno.entity.User;
import com.zeno.entity.UserRole;
import com.zeno.exception.BadRequestException;
import com.zeno.exception.ConflictException;
import com.zeno.exception.ErrorCodes;
import com.zeno.exception.UnauthorizedException;
import com.zeno.repository.UserRepository;
import com.zeno.security.AuthPrincipal;
import com.zeno.security.JwtService;
import com.zeno.security.TokenRevocationStore;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.authentication.InternalAuthenticationServiceException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Locale;
import java.util.Map;

/**
 * Registration, login, logout and credential management.
 */
@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final TokenRevocationStore tokenRevocationStore;
    private final AuditService auditService;

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder,
                       AuthenticationManager authenticationManager, JwtService jwtService,
                       TokenRevocationStore tokenRevocationStore, AuditService auditService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
        this.tokenRevocationStore = tokenRevocationStore;
        this.auditService = auditService;
    }

    /**
     * Creates a new account and immediately signs the user in.
     *
     * <p>Usernames and email addresses are stored lowercase so lookups are
     * case-insensitive and hosting URLs are canonical.</p>
     */
    @Transactional
    public AuthResponse register(RegisterRequest request, String clientIp) {
        String username = request.username().trim().toLowerCase(Locale.ROOT);
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        String fullName = request.fullName().trim();

        if (userRepository.existsByUsernameIgnoreCase(username)) {
            auditService.registrationFailed(username, "username_taken", clientIp);
            throw new ConflictException(ErrorCodes.USERNAME_TAKEN,
                    "That username is already taken. Please choose another one.",
                    Map.of("username", "That username is already taken."));
        }
        if (userRepository.existsByEmailIgnoreCase(email)) {
            auditService.registrationFailed(username, "email_taken", clientIp);
            throw new ConflictException(ErrorCodes.EMAIL_TAKEN,
                    "An account with that email address already exists.",
                    Map.of("email", "An account with that email address already exists."));
        }

        User user = new User(username, fullName, email,
                passwordEncoder.encode(request.password()), UserRole.USER);
        user = userRepository.saveAndFlush(user);

        auditService.registrationSucceeded(user.getId(), user.getUsername(), clientIp);
        return issueAuthResponse(user);
    }

    /**
     * Authenticates with username or email plus password and returns a fresh JWT.
     * Failures always produce the same generic message so account existence is
     * not revealed.
     */
    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request, String clientIp) {
        String identifier = request.identifier().trim();
        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(identifier, request.password()));
        } catch (InternalAuthenticationServiceException ex) {
            // Infrastructure failure (for example the database is unavailable) is not a
            // credential problem; let the generic 500 handler report it.
            throw new IllegalStateException("Authentication provider failed", ex);
        } catch (AuthenticationException ex) {
            auditService.loginFailed(identifier, clientIp);
            throw new UnauthorizedException(ErrorCodes.INVALID_CREDENTIALS,
                    "Invalid email/username or password.");
        }

        // The UserDetails name is the canonical lowercase username.
        User user = userRepository.findByUsernameIgnoreCase(authentication.getName())
                .orElseThrow(() -> new UnauthorizedException(ErrorCodes.INVALID_CREDENTIALS,
                        "Invalid email/username or password."));

        auditService.loginSucceeded(user.getId(), user.getUsername(), clientIp);
        return issueAuthResponse(user);
    }

    /**
     * Revokes the presented token until its natural expiration.
     */
    @Transactional(readOnly = true)
    public void logout(AuthPrincipal principal, String jti, Instant expiresAt, String clientIp) {
        tokenRevocationStore.revoke(jti, expiresAt);
        auditService.logout(principal.id(), principal.username(), clientIp);
    }

    /**
     * Returns the fresh profile of the authenticated account.
     */
    @Transactional(readOnly = true)
    public UserResponse currentUser(AuthPrincipal principal) {
        User user = userRepository.findById(principal.id())
                .orElseThrow(() -> new UnauthorizedException(ErrorCodes.UNAUTHENTICATED,
                        "Authentication is required to access this resource."));
        return UserResponse.from(user);
    }

    /**
     * Changes the password and invalidates every previously issued token
     * (including the caller's current token), forcing a fresh sign-in.
     */
    @Transactional
    public void changePassword(AuthPrincipal principal, ChangePasswordRequest request, String clientIp) {
        User user = userRepository.findById(principal.id())
                .orElseThrow(() -> new UnauthorizedException(ErrorCodes.UNAUTHENTICATED,
                        "Authentication is required to access this resource."));

        if (!passwordEncoder.matches(request.currentPassword(), user.getPassword())) {
            auditService.passwordChangeFailed(user.getId(), user.getUsername(), "invalid_current_password", clientIp);
            throw new BadRequestException(ErrorCodes.INVALID_CURRENT_PASSWORD,
                    "Your current password is incorrect.",
                    Map.of("currentPassword", "Your current password is incorrect."));
        }
        if (passwordEncoder.matches(request.newPassword(), user.getPassword())) {
            throw new BadRequestException(ErrorCodes.PASSWORD_UNCHANGED,
                    "Your new password must be different from your current password.",
                    Map.of("newPassword", "Your new password must be different from your current password."));
        }

        user.setPassword(passwordEncoder.encode(request.newPassword()));
        user.invalidateSessions();
        userRepository.saveAndFlush(user);

        auditService.passwordChanged(user.getId(), user.getUsername(), clientIp);
    }

    private AuthResponse issueAuthResponse(User user) {
        JwtService.IssuedToken issued = jwtService.issueToken(user);
        return new AuthResponse(issued.token(), issued.expiresAt(), UserResponse.from(user));
    }
}
