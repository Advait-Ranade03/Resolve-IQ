package com.resolveiq.controller;

import com.resolveiq.dto.ApiResponse;
import com.resolveiq.dto.DepartmentDtos.DepartmentRef;
import com.resolveiq.dto.DepartmentDtos.DepartmentRequest;
import com.resolveiq.dto.DepartmentDtos.DepartmentResponse;
import com.resolveiq.security.AuthenticatedUser;
import com.resolveiq.security.CurrentUser;
import com.resolveiq.service.DepartmentService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Departments")
@RestController
@RequestMapping("/api/v1/departments")
@RequiredArgsConstructor
public class DepartmentController {

    private final DepartmentService departmentService;

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<List<DepartmentResponse>> list() {
        return ApiResponse.ok(departmentService.list());
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<DepartmentRef> create(@Valid @RequestBody DepartmentRequest request, @CurrentUser AuthenticatedUser user) {
        return ApiResponse.ok(departmentService.create(request, user));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<DepartmentRef> update(@PathVariable UUID id, @Valid @RequestBody DepartmentRequest request,
                                             @CurrentUser AuthenticatedUser user) {
        return ApiResponse.ok(departmentService.update(id, request, user));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Void> delete(@PathVariable UUID id, @CurrentUser AuthenticatedUser user) {
        departmentService.delete(id, user);
        return ApiResponse.ok(null);
    }
}
