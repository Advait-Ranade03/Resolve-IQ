package com.resolveiq.security;

import com.resolveiq.enums.RoleName;
import java.util.Set;
import java.util.UUID;

/** The caller, rebuilt from a verified access token without a database lookup. */
public record AuthenticatedUser(UUID id, String email, String fullName, Set<RoleName> roles) {

    public boolean isAdmin() {
        return roles.contains(RoleName.ADMIN);
    }

    public boolean isStaff() {
        return isAdmin() || roles.contains(RoleName.SUPPORT_ENGINEER);
    }
}
