package com.resolveiq.service;

import com.resolveiq.audit.AuditService;
import com.resolveiq.dto.ConfigDtos.CategoryRequest;
import com.resolveiq.dto.ConfigDtos.CategoryResponse;
import com.resolveiq.entity.TicketCategoryConfig;
import com.resolveiq.enums.TicketCategory;
import com.resolveiq.exception.BusinessRuleException;
import com.resolveiq.exception.ResourceNotFoundException;
import com.resolveiq.repository.TicketCategoryConfigRepository;
import com.resolveiq.security.AuthenticatedUser;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CategoryService {

    private final TicketCategoryConfigRepository repository;
    private final AuditService audit;

    @Transactional(readOnly = true)
    public List<CategoryResponse> list() {
        return repository.findAllByOrderByDisplayName().stream()
                .map(c -> new CategoryResponse(c.getCode(), c.getDisplayName(), c.getDescription(),
                        c.getDefaultTeam(), c.isActive()))
                .toList();
    }

    @Transactional
    public List<CategoryResponse> update(TicketCategory code, CategoryRequest request, AuthenticatedUser actor) {
        if (code == TicketCategory.OTHER && !request.active()) {
            throw new BusinessRuleException("OTHER is the default category and must stay active");
        }
        TicketCategoryConfig category = repository.findByCode(code)
                .orElseThrow(() -> ResourceNotFoundException.of("Category", code));
        category.setDisplayName(request.displayName().trim());
        category.setDescription(request.description());
        category.setDefaultTeam(request.defaultTeam());
        category.setActive(request.active());
        audit.record(actor, "CATEGORY_UPDATED", "Category", code, "active=%s, team=%s"
                .formatted(request.active(), request.defaultTeam()));
        return list();
    }
}
