package com.resolveiq.service;

import com.resolveiq.audit.AuditService;
import com.resolveiq.dto.PageResponse;
import com.resolveiq.dto.UserDtos.CreateUserRequest;
import com.resolveiq.dto.UserDtos.EngineerResponse;
import com.resolveiq.dto.UserDtos.UpdateProfileRequest;
import com.resolveiq.dto.UserDtos.UpdateUserRequest;
import com.resolveiq.dto.UserDtos.UserResponse;
import com.resolveiq.entity.Department;
import com.resolveiq.entity.User;
import com.resolveiq.enums.RoleName;
import com.resolveiq.enums.SupportTeam;
import com.resolveiq.exception.BusinessRuleException;
import com.resolveiq.exception.InvalidRequestException;
import com.resolveiq.exception.ResourceNotFoundException;
import com.resolveiq.mapper.UserMapper;
import com.resolveiq.repository.DepartmentRepository;
import com.resolveiq.repository.RefreshTokenRepository;
import com.resolveiq.repository.RoleRepository;
import com.resolveiq.repository.TicketSpecifications;
import com.resolveiq.repository.UserRepository;
import com.resolveiq.security.AuthenticatedUser;
import java.time.Clock;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository users;
    private final RoleRepository roles;
    private final DepartmentRepository departments;
    private final RefreshTokenRepository refreshTokens;
    private final PasswordEncoder passwordEncoder;
    private final AuditService audit;
    private final UserMapper mapper;
    private final Clock clock;

    @Transactional(readOnly = true)
    public PageResponse<UserResponse> search(String q, RoleName role, Pageable pageable) {
        String pattern = q == null || q.isBlank() ? null : TicketSpecifications.likePattern(q);
        return PageResponse.of(users.search(pattern, role, pageable), mapper::toResponse);
    }

    @Transactional(readOnly = true)
    public UserResponse get(UUID id) {
        return mapper.toResponse(load(id));
    }

    @Transactional(readOnly = true)
    public List<EngineerResponse> engineers() {
        return users.findEngineersWithWorkload();
    }

    @Transactional
    public UserResponse create(CreateUserRequest request, AuthenticatedUser actor) {
        if (users.existsByEmailIgnoreCase(request.email().trim())) {
            throw new BusinessRuleException("An account with this email already exists");
        }
        User user = users.save(User.builder()
                .fullName(request.fullName().trim())
                .email(request.email().trim().toLowerCase())
                .passwordHash(passwordEncoder.encode(request.password()))
                .jobTitle(request.jobTitle())
                .supportTeam(teamFor(request.role(), request.supportTeam()))
                .department(department(request.departmentId()))
                .roles(new HashSet<>(Set.of(roles.findByName(request.role()))))
                .build());
        audit.record(actor, "USER_CREATED", "User", user.getId(), user.getEmail() + " as " + request.role());
        return mapper.toResponse(user);
    }

    @Transactional
    public UserResponse update(UUID id, UpdateUserRequest request, AuthenticatedUser actor) {
        User user = load(id);
        boolean roleChanged = !user.roleNames().equals(Set.of(request.role()));
        boolean deactivated = user.isActive() && !request.active();
        if (id.equals(actor.id()) && (roleChanged || deactivated)) {
            throw new BusinessRuleException("You cannot change your own role or deactivate yourself");
        }
        user.setFullName(request.fullName().trim());
        user.setJobTitle(request.jobTitle());
        user.setDepartment(department(request.departmentId()));
        user.setSupportTeam(teamFor(request.role(), request.supportTeam()));
        user.setActive(request.active());
        if (roleChanged) {
            user.getRoles().clear();
            user.getRoles().add(roles.findByName(request.role()));
        }
        audit.record(actor, "USER_UPDATED", "User", id, "role=%s, active=%s".formatted(request.role(), request.active()));
        if (roleChanged || deactivated) {
            // The running access token stays valid for at most its 15-minute lifetime.
            refreshTokens.revokeAllForUser(id, clock.instant());
        }
        return mapper.toResponse(user);
    }

    @Transactional
    public UserResponse updateProfile(UpdateProfileRequest request, AuthenticatedUser actor) {
        User user = load(actor.id());
        user.setFullName(request.fullName().trim());
        user.setJobTitle(request.jobTitle());
        return mapper.toResponse(user);
    }

    private User load(UUID id) {
        return users.findWithDetailsById(id).orElseThrow(() -> ResourceNotFoundException.of("User", id));
    }

    private Department department(UUID id) {
        return id == null ? null : departments.findById(id)
                .orElseThrow(() -> new InvalidRequestException("The department does not exist"));
    }

    private static SupportTeam teamFor(RoleName role, SupportTeam team) {
        if (role != RoleName.SUPPORT_ENGINEER) {
            return null;
        }
        return team == null ? SupportTeam.SERVICE_DESK : team;
    }
}
