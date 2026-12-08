package com.resolveiq.repository;

import com.resolveiq.dto.UserDtos.EngineerResponse;
import com.resolveiq.entity.User;
import com.resolveiq.enums.RoleName;
import com.resolveiq.enums.SupportTeam;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface UserRepository extends JpaRepository<User, UUID> {

    @EntityGraph(attributePaths = {"roles", "department"})
    Optional<User> findByEmailIgnoreCase(String email);

    @EntityGraph(attributePaths = {"roles", "department"})
    Optional<User> findWithDetailsById(UUID id);

    boolean existsByEmailIgnoreCase(String email);

    boolean existsByRolesName(RoleName name);

    boolean existsByDepartmentId(UUID departmentId);

    /** Roles are not join-fetched here: that would force paging in memory. They load in one batch instead. */
    @EntityGraph(attributePaths = "department")
    @Query("""
            select u from User u
            where (:pattern is null or lower(u.fullName) like :pattern escape '\\' or lower(u.email) like :pattern escape '\\')
              and (:role is null or exists (select 1 from u.roles r where r.name = :role))
            """)
    Page<User> search(String pattern, RoleName role, Pageable pageable);

    @Query("select distinct u from User u join u.roles r where u.active = true and r.name = :role")
    List<User> findActiveByRole(RoleName role);

    @Query("""
            select distinct u from User u join u.roles r
            where u.active = true and r.name = com.resolveiq.enums.RoleName.SUPPORT_ENGINEER and u.supportTeam = :team
            """)
    List<User> findActiveEngineersByTeam(SupportTeam team);

    @Query("""
            select new com.resolveiq.dto.UserDtos$EngineerResponse(u.id, u.fullName, u.supportTeam,
                (select count(t) from Ticket t where t.assignee = u
                    and t.status not in (com.resolveiq.enums.TicketStatus.RESOLVED, com.resolveiq.enums.TicketStatus.CLOSED)))
            from User u join u.roles r
            where u.active = true and r.name = com.resolveiq.enums.RoleName.SUPPORT_ENGINEER
            order by u.fullName
            """)
    List<EngineerResponse> findEngineersWithWorkload();
}
