package com.resolveiq.service;

import com.resolveiq.audit.AuditService;
import com.resolveiq.dto.DepartmentDtos.DepartmentRef;
import com.resolveiq.dto.DepartmentDtos.DepartmentRequest;
import com.resolveiq.dto.DepartmentDtos.DepartmentResponse;
import com.resolveiq.entity.Department;
import com.resolveiq.exception.BusinessRuleException;
import com.resolveiq.exception.ResourceNotFoundException;
import com.resolveiq.repository.DepartmentRepository;
import com.resolveiq.repository.TicketRepository;
import com.resolveiq.repository.UserRepository;
import com.resolveiq.security.AuthenticatedUser;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class DepartmentService {

    private final DepartmentRepository departments;
    private final UserRepository users;
    private final TicketRepository tickets;
    private final AuditService audit;

    @Transactional(readOnly = true)
    public List<DepartmentRef> activeNames() {
        return departments.findByActiveTrueOrderByName().stream()
                .map(d -> new DepartmentRef(d.getId(), d.getName())).toList();
    }

    @Transactional(readOnly = true)
    public List<DepartmentResponse> list() {
        return departments.findAllWithCounts();
    }

    @Transactional
    public DepartmentRef create(DepartmentRequest request, AuthenticatedUser actor) {
        if (departments.existsByNameIgnoreCase(request.name().trim())) {
            throw new BusinessRuleException("A department with this name already exists");
        }
        Department saved = departments.save(Department.builder().name(request.name().trim())
                .description(request.description()).active(request.active()).build());
        audit.record(actor, "DEPARTMENT_CREATED", "Department", saved.getId(), saved.getName());
        return new DepartmentRef(saved.getId(), saved.getName());
    }

    @Transactional
    public DepartmentRef update(UUID id, DepartmentRequest request, AuthenticatedUser actor) {
        Department department = load(id);
        if (departments.existsByNameIgnoreCaseAndIdNot(request.name().trim(), id)) {
            throw new BusinessRuleException("A department with this name already exists");
        }
        department.setName(request.name().trim());
        department.setDescription(request.description());
        department.setActive(request.active());
        audit.record(actor, "DEPARTMENT_UPDATED", "Department", id, department.getName());
        return new DepartmentRef(id, department.getName());
    }

    @Transactional
    public void delete(UUID id, AuthenticatedUser actor) {
        Department department = load(id);
        if (users.existsByDepartmentId(id)
                || tickets.exists((root, q, cb) -> cb.equal(root.get("department").get("id"), id))) {
            throw new BusinessRuleException("This department has users or tickets. Deactivate it instead.");
        }
        departments.delete(department);
        audit.record(actor, "DEPARTMENT_DELETED", "Department", id, department.getName());
    }

    private Department load(UUID id) {
        return departments.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Department", id));
    }
}
