package com.resolveiq.repository;

import com.resolveiq.dto.DepartmentDtos.DepartmentResponse;
import com.resolveiq.entity.Department;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface DepartmentRepository extends JpaRepository<Department, UUID> {

    List<Department> findByActiveTrueOrderByName();

    boolean existsByNameIgnoreCaseAndIdNot(String name, UUID id);

    boolean existsByNameIgnoreCase(String name);

    /** Counts come back in the same query instead of two extra queries per department. */
    @Query("""
            select new com.resolveiq.dto.DepartmentDtos$DepartmentResponse(
                d.id, d.name, d.description, d.active,
                (select count(u) from User u where u.department = d),
                (select count(t) from Ticket t where t.department = d
                    and t.status not in (com.resolveiq.enums.TicketStatus.RESOLVED, com.resolveiq.enums.TicketStatus.CLOSED)))
            from Department d order by d.name
            """)
    List<DepartmentResponse> findAllWithCounts();
}
