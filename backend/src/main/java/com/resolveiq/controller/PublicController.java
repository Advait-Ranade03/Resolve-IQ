package com.resolveiq.controller;

import com.resolveiq.config.AppProperties;
import com.resolveiq.dto.ApiResponse;
import com.resolveiq.dto.DepartmentDtos.DepartmentRef;
import com.resolveiq.service.DepartmentService;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** What the registration page needs before anyone is signed in. */
@Tag(name = "Public")
@RestController
@RequestMapping("/api/v1/public")
@RequiredArgsConstructor
public class PublicController {

    private final DepartmentService departmentService;
    private final AppProperties properties;

    public record RegistrationInfo(String organizationName, List<DepartmentRef> departments) {
    }

    @GetMapping("/registration-info")
    public ApiResponse<RegistrationInfo> registrationInfo() {
        return ApiResponse.ok(new RegistrationInfo(properties.organizationName(), departmentService.activeNames()));
    }
}
