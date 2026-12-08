package com.resolveiq.audit;

import com.resolveiq.dto.ConfigDtos.AuditLogResponse;
import com.resolveiq.dto.PageResponse;
import com.resolveiq.entity.AuditLog;
import com.resolveiq.repository.AuditLogRepository;
import com.resolveiq.security.AuthenticatedUser;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Security and administration trail. Day-to-day ticket changes live in ticket_history instead. */
@Service
@RequiredArgsConstructor
public class AuditService {

    private final AuditLogRepository repository;

    /** Joins the caller's transaction: the action and its audit entry commit or roll back together. */
    @Transactional
    public void record(AuthenticatedUser actor, String action, String entityType, Object entityId, String details) {
        save(actor.id(), actor.email(), action, entityType, entityId, details);
    }

    /** For sign-ins, when there is no authenticated caller yet. */
    @Transactional
    public void recordAuthentication(UUID userId, String email, String action) {
        save(userId, email, action, "User", userId, null);
    }

    @Transactional(readOnly = true)
    public PageResponse<AuditLogResponse> list(int page, int size) {
        var pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        return PageResponse.of(repository.findAll(pageable), a -> new AuditLogResponse(a.getId(), a.getActorEmail(),
                a.getAction(), a.getEntityType(), a.getEntityId(), a.getDetails(), a.getCreatedAt()));
    }

    private void save(UUID actorId, String email, String action, String type, Object entityId, String details) {
        repository.save(AuditLog.builder().actorId(actorId).actorEmail(email).action(action).entityType(type)
                .entityId(entityId == null ? null : entityId.toString()).details(details).build());
    }
}
