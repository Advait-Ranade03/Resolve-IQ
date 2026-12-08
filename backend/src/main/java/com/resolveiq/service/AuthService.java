package com.resolveiq.service;

import com.resolveiq.audit.AuditService;
import com.resolveiq.config.AppProperties;
import com.resolveiq.dto.AuthDtos.AuthResponse;
import com.resolveiq.dto.AuthDtos.ChangePasswordRequest;
import com.resolveiq.dto.AuthDtos.LoginRequest;
import com.resolveiq.dto.AuthDtos.RegisterRequest;
import com.resolveiq.entity.Department;
import com.resolveiq.entity.RefreshToken;
import com.resolveiq.entity.User;
import com.resolveiq.enums.RoleName;
import com.resolveiq.exception.AuthenticationFailedException;
import com.resolveiq.exception.BusinessRuleException;
import com.resolveiq.exception.InvalidRequestException;
import com.resolveiq.exception.ResourceNotFoundException;
import com.resolveiq.mapper.UserMapper;
import com.resolveiq.repository.DepartmentRepository;
import com.resolveiq.repository.RefreshTokenRepository;
import com.resolveiq.repository.RoleRepository;
import com.resolveiq.repository.UserRepository;
import com.resolveiq.security.AuthenticatedUser;
import com.resolveiq.security.JwtService;
import com.resolveiq.security.LoginAttemptService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sign-in with short-lived access tokens and rotating refresh tokens. Every refresh replaces the
 * token; presenting an already replaced one means it was copied, and ends the whole session.
 */
@Slf4j
@Service
public class AuthService {

    private static final String BAD_CREDENTIALS = "Email or password is incorrect";
    private static final String SESSION_ENDED = "Your session has ended. Please sign in again.";

    private final UserRepository users;
    private final RoleRepository roles;
    private final DepartmentRepository departments;
    private final RefreshTokenRepository refreshTokens;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final LoginAttemptService loginAttempts;
    private final AuditService audit;
    private final UserMapper mapper;
    private final AppProperties.Security config;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();
    private final String dummyHash;

    public AuthService(UserRepository users, RoleRepository roles, DepartmentRepository departments,
                       RefreshTokenRepository refreshTokens, PasswordEncoder passwordEncoder, JwtService jwtService,
                       LoginAttemptService loginAttempts, AuditService audit, UserMapper mapper,
                       AppProperties properties, Clock clock) {
        this.users = users;
        this.roles = roles;
        this.departments = departments;
        this.refreshTokens = refreshTokens;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.loginAttempts = loginAttempts;
        this.audit = audit;
        this.mapper = mapper;
        this.config = properties.security();
        this.clock = clock;
        this.dummyHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    /** {@code refreshToken} is the raw value for the cookie; only its hash is stored. */
    public record Session(AuthResponse response, String refreshToken) {
    }

    /** noRollbackFor: the audit entry of a failed sign-in must be committed although the request fails. */
    @Transactional(noRollbackFor = AuthenticationFailedException.class)
    public Session login(LoginRequest request, String clientAddress) {
        String email = request.email().trim();
        loginAttempts.assertAllowed(email, clientAddress);
        Optional<User> found = users.findByEmailIgnoreCase(email);
        // Always verify against some hash, so response time does not reveal which emails exist.
        boolean matches = passwordEncoder.matches(request.password(), found.map(User::getPasswordHash).orElse(dummyHash));
        if (found.isEmpty() || !matches || !found.get().isActive()) {
            loginAttempts.recordFailure(email, clientAddress);
            audit.recordAuthentication(found.map(User::getId).orElse(null), email, "LOGIN_FAILED");
            throw new AuthenticationFailedException(BAD_CREDENTIALS);
        }
        loginAttempts.recordSuccess(email, clientAddress);
        User user = found.get();
        user.setLastLoginAt(clock.instant());
        audit.recordAuthentication(user.getId(), user.getEmail(), "LOGIN");
        return openSession(user, UUID.randomUUID());
    }

    /** Self-registration always yields an EMPLOYEE; other roles are granted by an administrator. */
    @Transactional
    public Session register(RegisterRequest request) {
        if (users.existsByEmailIgnoreCase(request.email().trim())) {
            throw new BusinessRuleException("An account with this email already exists");
        }
        Department department = departments.findById(request.departmentId()).filter(Department::isActive)
                .orElseThrow(() -> new InvalidRequestException("Please choose a valid department"));
        User user = users.save(User.builder()
                .fullName(request.fullName().trim())
                .email(request.email().trim().toLowerCase())
                .passwordHash(passwordEncoder.encode(request.password()))
                .jobTitle(request.jobTitle())
                .department(department)
                .roles(new java.util.HashSet<>(Set.of(roles.findByName(RoleName.EMPLOYEE))))
                .lastLoginAt(clock.instant())
                .build());
        return openSession(user, UUID.randomUUID());
    }

    /** The exception must not undo revoking a stolen token family, hence noRollbackFor. */
    @Transactional(noRollbackFor = AuthenticationFailedException.class)
    public Session refresh(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new AuthenticationFailedException(SESSION_ENDED);
        }
        Instant now = clock.instant();
        RefreshToken token = refreshTokens.findByTokenHash(hash(rawToken))
                .filter(t -> t.getRevokedAt() == null && t.getExpiresAt().isAfter(now))
                .orElseThrow(() -> new AuthenticationFailedException(SESSION_ENDED));
        if (token.getRotatedAt() != null && token.getRotatedAt().plus(config.refreshReuseGrace()).isBefore(now)) {
            log.warn("Refresh token reuse detected for user {}; revoking the session", token.getUser().getId());
            refreshTokens.revokeFamily(token.getFamilyId(), now);
            throw new AuthenticationFailedException(SESSION_ENDED);
        }
        User user = users.findWithDetailsById(token.getUser().getId()).filter(User::isActive)
                .orElseThrow(() -> new AuthenticationFailedException(SESSION_ENDED));
        if (token.getRotatedAt() == null) {
            token.setRotatedAt(now);
        }
        return openSession(user, token.getFamilyId());
    }

    @Transactional
    public void logout(String rawToken) {
        if (rawToken != null && !rawToken.isBlank()) {
            refreshTokens.findByTokenHash(hash(rawToken))
                    .ifPresent(t -> refreshTokens.revokeFamily(t.getFamilyId(), clock.instant()));
        }
    }

    /** Signs out every device, including this one, after the password changes. */
    @Transactional
    public void changePassword(ChangePasswordRequest request, AuthenticatedUser actor) {
        User user = users.findById(actor.id()).orElseThrow(() -> ResourceNotFoundException.of("User", actor.id()));
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new InvalidRequestException("The current password is incorrect");
        }
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        audit.record(actor, "PASSWORD_CHANGED", "User", actor.id(), null);
        refreshTokens.revokeAllForUser(actor.id(), clock.instant());
    }

    private Session openSession(User user, UUID familyId) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        refreshTokens.save(RefreshToken.builder().user(user).familyId(familyId).tokenHash(hash(raw))
                .expiresAt(clock.instant().plus(config.refreshTokenTtl())).build());
        JwtService.AccessToken access = jwtService.issue(user);
        return new Session(new AuthResponse(access.value(), access.expiresAt(), mapper.toResponse(user)), raw);
    }

    /** A fast hash is fine here: the input is 256 random bits, not a guessable password. */
    private static String hash(String raw) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
