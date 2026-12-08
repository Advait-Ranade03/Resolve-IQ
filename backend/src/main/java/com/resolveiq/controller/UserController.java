package com.resolveiq.controller;

import com.resolveiq.dto.ApiResponse;
import com.resolveiq.dto.PageResponse;
import com.resolveiq.dto.UserDtos.CreateUserRequest;
import com.resolveiq.dto.UserDtos.EngineerResponse;
import com.resolveiq.dto.UserDtos.UpdateUserRequest;
import com.resolveiq.dto.UserDtos.UserResponse;
import com.resolveiq.enums.RoleName;
import com.resolveiq.security.AuthenticatedUser;
import com.resolveiq.security.CurrentUser;
import com.resolveiq.service.UserService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Users")
@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
public class UserController {

    private static final Map<String, String> SORT_FIELDS =
            Map.of("name", "fullName", "email", "email", "createdAt", "createdAt");

    private final UserService userService;

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<PageResponse<UserResponse>> search(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) RoleName role,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(PageRequests.MAX_SIZE) int size,
            @RequestParam(defaultValue = "name,asc") String sort) {
        return ApiResponse.ok(userService.search(q, role, PageRequests.of(page, size, sort, SORT_FIELDS)));
    }

    @GetMapping("/engineers")
    @PreAuthorize("hasAnyRole('ADMIN', 'SUPPORT_ENGINEER')")
    public ApiResponse<List<EngineerResponse>> engineers() {
        return ApiResponse.ok(userService.engineers());
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<UserResponse> create(@Valid @RequestBody CreateUserRequest request, @CurrentUser AuthenticatedUser user) {
        return ApiResponse.ok(userService.create(request, user));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<UserResponse> update(@PathVariable UUID id, @Valid @RequestBody UpdateUserRequest request,
                                            @CurrentUser AuthenticatedUser user) {
        return ApiResponse.ok(userService.update(id, request, user));
    }
}
