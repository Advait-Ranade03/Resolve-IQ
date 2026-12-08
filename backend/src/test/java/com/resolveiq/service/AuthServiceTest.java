package com.resolveiq.service;

import static com.resolveiq.TestData.NOW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.resolveiq.TestData;
import com.resolveiq.audit.AuditService;
import com.resolveiq.config.AppProperties;
import com.resolveiq.dto.AuthDtos.LoginRequest;
import com.resolveiq.entity.RefreshToken;
import com.resolveiq.entity.User;
import com.resolveiq.enums.RoleName;
import com.resolveiq.exception.AuthenticationFailedException;
import com.resolveiq.exception.TooManyRequestsException;
import com.resolveiq.mapper.UserMapper;
import com.resolveiq.repository.DepartmentRepository;
import com.resolveiq.repository.RefreshTokenRepository;
import com.resolveiq.repository.RoleRepository;
import com.resolveiq.repository.UserRepository;
import com.resolveiq.security.JwtService;
import com.resolveiq.security.LoginAttemptService;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

class AuthServiceTest {

    private final UserRepository users = mock();
    private final RefreshTokenRepository tokens = mock();
    private final JwtService jwt = mock();
    private final AuditService audit = mock();
    private final AppProperties properties = mock();
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private final User user = TestData.user(UUID.randomUUID(), RoleName.EMPLOYEE);
    private AuthService service;

    @BeforeEach
    void setUp() {
        when(properties.security()).thenReturn(new AppProperties.Security("x", false, Duration.ofMinutes(15),
                Duration.ofDays(7), Duration.ofSeconds(20), false, 3, Duration.ofMinutes(10)));
        service = new AuthService(users, mock(RoleRepository.class), mock(DepartmentRepository.class), tokens, encoder, jwt,
                new LoginAttemptService(properties, clock), audit, new UserMapper(), properties, clock);
        user.setPasswordHash(encoder.encode("Secret123"));
        when(users.findByEmailIgnoreCase("ada@test.example")).thenReturn(Optional.of(user));
        when(users.findWithDetailsById(user.getId())).thenReturn(Optional.of(user));
        when(jwt.issue(user)).thenReturn(new JwtService.AccessToken("jwt", NOW.plusSeconds(900)));
    }

    private RefreshToken token(Duration rotatedAgo) {
        return RefreshToken.builder().user(user).familyId(UUID.randomUUID()).expiresAt(NOW.plusSeconds(1000))
                .rotatedAt(rotatedAgo == null ? null : NOW.minus(rotatedAgo)).build();
    }

    @Test
    void storesOnlyTheHashOfTheRefreshToken() {
        var session = service.login(new LoginRequest("ada@test.example", "Secret123"), "10.0.0.1");
        ArgumentCaptor<RefreshToken> saved = ArgumentCaptor.forClass(RefreshToken.class);
        verify(tokens).save(saved.capture());
        assertThat(session.response().accessToken()).isEqualTo("jwt");
        assertThat(saved.getValue().getTokenHash()).hasSize(64).isNotEqualTo(session.refreshToken());
    }

    @Test
    void givesTheSameAnswerForAWrongPasswordAnUnknownUserAndADisabledAccount() {
        assertThatThrownBy(() -> service.login(new LoginRequest("ada@test.example", "wrong"), "a"))
                .isInstanceOf(AuthenticationFailedException.class).hasMessage("Email or password is incorrect");
        assertThatThrownBy(() -> service.login(new LoginRequest("nobody@test.example", "wrong"), "a"))
                .hasMessage("Email or password is incorrect");
        user.setActive(false);
        assertThatThrownBy(() -> service.login(new LoginRequest("ada@test.example", "Secret123"), "a"))
                .hasMessage("Email or password is incorrect");
    }

    @Test
    void locksAfterRepeatedFailuresButOnlyForThatAddress() {
        for (int i = 0; i < 3; i++) {
            assertThatThrownBy(() -> service.login(new LoginRequest("ada@test.example", "wrong"), "attacker"))
                    .isInstanceOf(AuthenticationFailedException.class);
        }
        assertThatThrownBy(() -> service.login(new LoginRequest("ada@test.example", "Secret123"), "attacker"))
                .isInstanceOf(TooManyRequestsException.class);
        assertThat(service.login(new LoginRequest("ada@test.example", "Secret123"), "home")).isNotNull();
    }

    @Test
    void refreshRotatesWithinTheSameFamily() {
        RefreshToken old = token(null);
        when(tokens.findByTokenHash(anyString())).thenReturn(Optional.of(old));
        service.refresh("raw");
        ArgumentCaptor<RefreshToken> saved = ArgumentCaptor.forClass(RefreshToken.class);
        verify(tokens).save(saved.capture());
        assertThat(old.getRotatedAt()).isEqualTo(NOW);
        assertThat(saved.getValue().getFamilyId()).isEqualTo(old.getFamilyId());
    }

    @Test
    void replayingAnOldTokenEndsTheWholeSession() {
        RefreshToken stolen = token(Duration.ofMinutes(5));
        when(tokens.findByTokenHash(anyString())).thenReturn(Optional.of(stolen));
        assertThatThrownBy(() -> service.refresh("raw")).isInstanceOf(AuthenticationFailedException.class);
        verify(tokens).revokeFamily(stolen.getFamilyId(), NOW);
        verify(tokens, never()).save(any());
    }

    @Test
    void twoTabsRefreshingTogetherIsNotTheft() {
        when(tokens.findByTokenHash(anyString())).thenReturn(Optional.of(token(Duration.ofSeconds(3))));
        assertThat(service.refresh("raw")).isNotNull();
        verify(tokens, never()).revokeFamily(any(), any());
    }
}
