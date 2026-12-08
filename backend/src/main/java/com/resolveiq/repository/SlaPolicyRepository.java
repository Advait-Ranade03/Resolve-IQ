package com.resolveiq.repository;

import com.resolveiq.entity.SlaPolicy;
import com.resolveiq.enums.TicketPriority;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SlaPolicyRepository extends JpaRepository<SlaPolicy, UUID> {

    Optional<SlaPolicy> findByPriority(TicketPriority priority);
}
