package com.resolveiq.entity;

import com.resolveiq.enums.SupportTeam;
import com.resolveiq.enums.TicketCategory;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** Admin-editable presentation and routing for a category. The set of codes itself is fixed. */
@Getter
@Setter
@Entity
@Table(name = "ticket_categories")
public class TicketCategoryConfig extends BaseEntity {

    @Enumerated(EnumType.STRING)
    private TicketCategory code;

    private String displayName;
    private String description;

    @Enumerated(EnumType.STRING)
    private SupportTeam defaultTeam;

    private boolean active;
}
