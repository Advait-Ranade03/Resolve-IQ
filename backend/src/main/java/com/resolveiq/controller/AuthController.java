package com.resolveiq.controller;

import com.resolveiq.config.AppProperties;
import com.resolveiq.dto.ApiResponse;
import com.resolveiq.dto.AuthDtos.AuthResponse;
import com.resolveiq.dto.AuthDtos.ChangePasswordRequest;
import com.resolveiq.dto.AuthDtos.LoginRequest;
import com.resolveiq.dto.AuthDtos.RegisterRequest;
import com.resolveiq.dto.UserDtos.UpdateProfileRequest;
import com.resolveiq.dto.UserDtos.UserResponse;
import com.resolveiq.security.AuthenticatedUser;
import com.resolveiq.security.CurrentUser;
import com.resolveiq.service.AuthService;
import com.resolveiq.service.UserService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Authentication")
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    static final String COOKIE = "resolveiq_refresh";

    private final AuthService authService;
    private final UserService userService;
    private final AppProperties properties;

    @PostMapping("/login")
    public ResponseEntity<ApiResponse<AuthResponse>> login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        return withCookie(HttpStatus.OK, authService.login(request, http.getRemoteAddr()));
    }

    @PostMapping("/register")
    public ResponseEntity<ApiResponse<AuthResponse>> register(@Valid @RequestBody RegisterRequest request) {
        return withCookie(HttpStatus.CREATED, authService.register(request));
    }

    @PostMapping("/refresh")
    public ResponseEntity<ApiResponse<AuthResponse>> refresh(@CookieValue(name = COOKIE, required = false) String token) {
        return withCookie(HttpStatus.OK, authService.refresh(token));
    }

    @PostMapping("/logout")
    public ResponseEntity<ApiResponse<Void>> logout(@CookieValue(name = COOKIE, required = false) String token) {
        authService.logout(token);
        return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO)).body(ApiResponse.ok(null));
    }

    @GetMapping("/me")
    public ApiResponse<UserResponse> me(@CurrentUser AuthenticatedUser user) {
        return ApiResponse.ok(userService.get(user.id()));
    }

    @PutMapping("/me")
    public ApiResponse<UserResponse> updateProfile(@Valid @RequestBody UpdateProfileRequest request,
                                                   @CurrentUser AuthenticatedUser user) {
        return ApiResponse.ok(userService.updateProfile(request, user));
    }

    @PostMapping("/change-password")
    public ApiResponse<Void> changePassword(@Valid @RequestBody ChangePasswordRequest request,
                                            @CurrentUser AuthenticatedUser user) {
        authService.changePassword(request, user);
        return ApiResponse.ok(null);
    }

    private ResponseEntity<ApiResponse<AuthResponse>> withCookie(HttpStatus status, AuthService.Session session) {
        return ResponseEntity.status(status)
                .header(HttpHeaders.SET_COOKIE, cookie(session.refreshToken(), properties.security().refreshTokenTtl()))
                .body(ApiResponse.ok(session.response()));
    }

    private String cookie(String value, Duration maxAge) {
        return ResponseCookie.from(COOKIE, value).httpOnly(true).secure(properties.security().secureCookies())
                .sameSite("Strict").path("/api/v1/auth").maxAge(maxAge).build().toString();
    }
}
