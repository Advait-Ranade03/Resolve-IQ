package com.resolveiq.integration;

import com.resolveiq.entity.Department;
import com.resolveiq.entity.User;
import com.resolveiq.enums.RoleName;
import com.resolveiq.enums.SupportTeam;
import com.resolveiq.repository.DepartmentRepository;
import com.resolveiq.repository.RoleRepository;
import com.resolveiq.repository.UserRepository;
import com.resolveiq.security.AuthenticatedUser;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Creates uniquely named rows, so tests do not depend on each other or on an empty database. */
record Fixtures(UserRepository users, RoleRepository roles, DepartmentRepository departments, PasswordEncoder encoder) {

    static final String PASSWORD = "Password1";

    AuthenticatedUser create(RoleName role) {
        String unique = UUID.randomUUID().toString().substring(0, 8);
        Department department = departments.save(Department.builder().name("Dept " + unique).build());
        User user = users.save(User.builder().fullName(role + " " + unique).email(unique + "@test.example")
                .passwordHash(encoder.encode(PASSWORD)).department(department)
                .supportTeam(role == RoleName.SUPPORT_ENGINEER ? SupportTeam.NETWORK_OPERATIONS : null)
                .roles(new HashSet<>(Set.of(roles.findByName(role)))).build());
        return new AuthenticatedUser(user.getId(), user.getEmail(), user.getFullName(), Set.of(role));
    }
}
