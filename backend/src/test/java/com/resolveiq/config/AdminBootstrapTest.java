package com.resolveiq.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.resolveiq.entity.Role;
import com.resolveiq.entity.User;
import com.resolveiq.enums.RoleName;
import com.resolveiq.repository.RoleRepository;
import com.resolveiq.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.password.PasswordEncoder;

class AdminBootstrapTest {

    private final UserRepository users = mock(UserRepository.class);
    private final RoleRepository roles = mock(RoleRepository.class);
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);

    private void run(String email, String password) {
        new AdminBootstrap(users, roles, encoder, email, password).run(null);
    }

    @Test
    void createsTheFirstAdministratorWithAHashedPassword() {
        when(roles.findByName(RoleName.ADMIN)).thenReturn(mock(Role.class));
        when(encoder.encode("Secret123")).thenReturn("hash");

        run(" Boss@Example.com ", "Secret123");

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(users).save(saved.capture());
        assertThat(saved.getValue().getEmail()).isEqualTo("boss@example.com");
        assertThat(saved.getValue().getPasswordHash()).isEqualTo("hash");
        assertThat(saved.getValue().isActive()).isTrue();
    }

    @Test
    void changesNothingOnceAnAdministratorExists() {
        when(users.existsByRolesName(RoleName.ADMIN)).thenReturn(true);
        run("boss@example.com", "Secret123");
        verify(users, never()).save(any());
    }

    @Test
    void isOffWithoutAnEmail() {
        run("", "");
        verifyNoInteractions(users);
    }

    @Test
    void refusesAWeakPassword() {
        assertThatThrownBy(() -> run("boss@example.com", "short")).hasMessageContaining("ADMIN_PASSWORD");
        verify(users, never()).save(any());
    }
}
