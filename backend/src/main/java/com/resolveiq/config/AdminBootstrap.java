package com.resolveiq.config;

import com.resolveiq.dto.AuthDtos;
import com.resolveiq.entity.User;
import com.resolveiq.enums.RoleName;
import com.resolveiq.repository.RoleRepository;
import com.resolveiq.repository.UserRepository;
import java.util.HashSet;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Creates the first administrator from ADMIN_EMAIL and ADMIN_PASSWORD, because self-registration only
 * ever creates employees. Does nothing once any administrator exists, so it cannot reset an account.
 * Runs after the demo seeder, which needs an empty database.
 */
@Slf4j
@Component
@Order(Ordered.LOWEST_PRECEDENCE)
public class AdminBootstrap implements ApplicationRunner {

    private final UserRepository users;
    private final RoleRepository roles;
    private final PasswordEncoder passwordEncoder;
    private final String email;
    private final String password;

    public AdminBootstrap(UserRepository users, RoleRepository roles, PasswordEncoder passwordEncoder,
                          @Value("${app.bootstrap-admin.email:}") String email,
                          @Value("${app.bootstrap-admin.password:}") String password) {
        this.users = users;
        this.roles = roles;
        this.passwordEncoder = passwordEncoder;
        this.email = email.trim().toLowerCase();
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (email.isEmpty() || users.existsByRolesName(RoleName.ADMIN)) {
            return;
        }
        if (!password.matches(AuthDtos.PASSWORD_PATTERN)) {
            throw new IllegalStateException("ADMIN_PASSWORD " + AuthDtos.PASSWORD_MESSAGE);
        }
        if (users.existsByEmailIgnoreCase(email)) {
            throw new IllegalStateException("ADMIN_EMAIL already belongs to an account that is not an administrator");
        }
        users.save(User.builder()
                .fullName("Administrator")
                .email(email)
                .passwordHash(passwordEncoder.encode(password))
                .roles(new HashSet<>(Set.of(roles.findByName(RoleName.ADMIN))))
                .build());
        log.info("Created the first administrator account");
    }
}
