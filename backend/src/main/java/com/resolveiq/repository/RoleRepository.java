package com.resolveiq.repository;

import com.resolveiq.entity.Role;
import com.resolveiq.enums.RoleName;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RoleRepository extends JpaRepository<Role, UUID> {

    Role findByName(RoleName name);
}
