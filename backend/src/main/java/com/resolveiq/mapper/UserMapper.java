package com.resolveiq.mapper;

import com.resolveiq.dto.DepartmentDtos.DepartmentRef;
import com.resolveiq.dto.UserDtos.UserRef;
import com.resolveiq.dto.UserDtos.UserResponse;
import com.resolveiq.entity.Department;
import com.resolveiq.entity.User;
import com.resolveiq.enums.RoleName;
import java.util.Comparator;
import org.springframework.stereotype.Component;

@Component
public class UserMapper {

    public UserResponse toResponse(User u) {
        // RoleName is declared from most to least privileged.
        RoleName role = u.roleNames().stream().min(Comparator.naturalOrder()).orElse(RoleName.EMPLOYEE);
        return new UserResponse(u.getId(), u.getFullName(), u.getEmail(), u.getJobTitle(), role, u.getSupportTeam(),
                toRef(u.getDepartment()), u.isActive(), u.getLastLoginAt(), u.getCreatedAt());
    }

    public UserRef toRef(User u) {
        return u == null ? null : new UserRef(u.getId(), u.getFullName(), u.getJobTitle());
    }

    public DepartmentRef toRef(Department d) {
        return d == null ? null : new DepartmentRef(d.getId(), d.getName());
    }
}
