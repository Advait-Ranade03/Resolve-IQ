package com.resolveiq.entity;

import com.resolveiq.enums.SearchMode;
import com.resolveiq.rag.SourceReference;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.util.List;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "retrieval_history")
public class RetrievalHistory extends BaseEntity {

    private UUID userId;
    private String question;

    @Column(columnDefinition = "text")
    private String answer;

    private boolean grounded;
    private Double topScore;

    @JdbcTypeCode(SqlTypes.JSON)
    private List<SourceReference> sources;

    private String provider;

    @Enumerated(EnumType.STRING)
    private SearchMode searchMode;

    private long latencyMs;
}
