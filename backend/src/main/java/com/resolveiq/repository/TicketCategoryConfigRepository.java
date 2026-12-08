package com.resolveiq.repository;

import com.resolveiq.entity.TicketCategoryConfig;
import com.resolveiq.enums.TicketCategory;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TicketCategoryConfigRepository extends JpaRepository<TicketCategoryConfig, UUID> {

    Optional<TicketCategoryConfig> findByCode(TicketCategory code);

    List<TicketCategoryConfig> findAllByOrderByDisplayName();
}
