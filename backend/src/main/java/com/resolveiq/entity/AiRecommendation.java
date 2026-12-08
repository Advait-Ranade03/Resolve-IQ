package com.resolveiq.entity;

import com.resolveiq.enums.RecommendationDecision;
import com.resolveiq.enums.RecommendationStatus;
import com.resolveiq.enums.RecommendationType;
import com.resolveiq.enums.Severity;
import com.resolveiq.enums.SupportTeam;
import com.resolveiq.enums.TicketCategory;
import com.resolveiq.enums.TicketPriority;
import com.resolveiq.rag.SourceReference;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "ai_recommendations")
public class AiRecommendation extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ticket_id")
    private Ticket ticket;

    @Enumerated(EnumType.STRING)
    private RecommendationType type;

    @Enumerated(EnumType.STRING)
    @Builder.Default
    private RecommendationStatus status = RecommendationStatus.PENDING;

    @Enumerated(EnumType.STRING)
    @Builder.Default
    private RecommendationDecision decision = RecommendationDecision.PENDING;

    @Enumerated(EnumType.STRING)
    private TicketCategory suggestedCategory;

    @Enumerated(EnumType.STRING)
    private TicketPriority suggestedPriority;

    @Enumerated(EnumType.STRING)
    private Severity severity;

    @Enumerated(EnumType.STRING)
    private SupportTeam suggestedTeam;

    @Column(columnDefinition = "text")
    private String summary;

    @Column(columnDefinition = "text")
    private String recommendedResolution;

    @Column(columnDefinition = "text")
    private String reasoning;

    @JdbcTypeCode(SqlTypes.JSON)
    @Builder.Default
    private List<String> keywords = new ArrayList<>();

    @JdbcTypeCode(SqlTypes.JSON)
    @Builder.Default
    private List<String> possibleCauses = new ArrayList<>();

    @JdbcTypeCode(SqlTypes.JSON)
    @Builder.Default
    private List<String> troubleshootingSteps = new ArrayList<>();

    @JdbcTypeCode(SqlTypes.JSON)
    @Builder.Default
    private List<SourceReference> sources = new ArrayList<>();

    private Double confidence;
    private String provider;
    private String model;
    private int attempts;
    private Long latencyMs;
    private String errorMessage;
}
