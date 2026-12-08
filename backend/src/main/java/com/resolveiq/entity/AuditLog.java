package com.resolveiq.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** Deliberately holds no foreign key to users: the trail must outlive the account. */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "audit_logs")
public class AuditLog extends BaseEntity {

    private UUID actorId;
    private String actorEmail;
    private String action;
    private String entityType;
    private String entityId;
    private String details;
}
