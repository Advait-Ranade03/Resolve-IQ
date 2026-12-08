package com.resolveiq.entity;

import com.resolveiq.enums.TicketPriority;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "sla_policies")
public class SlaPolicy extends BaseEntity {

    @Enumerated(EnumType.STRING)
    private TicketPriority priority;

    private int responseMinutes;
    private int resolutionMinutes;
}
