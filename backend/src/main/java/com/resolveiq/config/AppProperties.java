package com.resolveiq.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Type-safe, validated view of everything under "app" in application.yml. */
@Validated
@ConfigurationProperties("app")
public record AppProperties(
        @NotBlank String organizationName,
        @NotBlank String frontendUrl,
        @Valid @NotNull Security security,
        @Valid @NotNull Ai ai,
        @Valid @NotNull Rag rag,
        @Valid @NotNull Storage storage,
        @Valid @NotNull Mail mail,
        @NotNull Map<String, String> settings,
        @NotNull Demo demo) {

    public record Security(String jwtSecret, boolean allowEphemeralSecret,
                           @NotNull Duration accessTokenTtl, @NotNull Duration refreshTokenTtl,
                           @NotNull Duration refreshReuseGrace, boolean secureCookies,
                           @Min(1) int maxLoginFailures, @NotNull Duration loginLockout) {
    }

    public record Ai(@NotBlank String provider, @NotNull Duration timeout, @Min(1) @Max(5) int maxAttempts,
                     @NotNull Duration retryBackoff, @Min(1) @Max(32) int workerThreads,
                     @Min(1) int circuitFailureThreshold, @NotNull Duration circuitCooldown,
                     @NotNull Duration staleAfter) {
    }

    public record Rag(@Min(200) int chunkSize, @Min(0) int chunkOverlap, @Min(1) @Max(20) int topK) {
    }

    public record Storage(@NotBlank String directory) {
    }

    public record Mail(boolean enabled, @NotBlank String from, @Min(1) int maxAttempts) {
    }

    public record Demo(boolean enabled, String password) {
    }
}
