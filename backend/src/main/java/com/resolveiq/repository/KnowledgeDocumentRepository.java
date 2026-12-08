package com.resolveiq.repository;

import com.resolveiq.dto.KnowledgeDtos.DocumentResponse;
import com.resolveiq.entity.KnowledgeDocument;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface KnowledgeDocumentRepository extends JpaRepository<KnowledgeDocument, UUID> {

    Optional<KnowledgeDocument> findByChecksum(String checksum);

    /** A projection: listing documents must not load their full text. */
    @Query("""
            select new com.resolveiq.dto.KnowledgeDtos$DocumentResponse(d.id, d.title, d.fileName, d.fileType,
                d.category, d.audience, d.status, d.chunkCount, d.sizeBytes, d.errorMessage, d.indexedAt, d.createdAt)
            from KnowledgeDocument d
            where :includeInternal = true or d.audience = com.resolveiq.enums.DocumentAudience.EVERYONE
            order by d.title
            """)
    List<DocumentResponse> findSummaries(boolean includeInternal);

    @Modifying
    @Query("""
            update KnowledgeDocument d set d.status = com.resolveiq.enums.DocumentStatus.PROCESSING, d.updatedAt = :now
            where d.id = :id and d.status = com.resolveiq.enums.DocumentStatus.PENDING
            """)
    int claim(UUID id, Instant now);

    @Modifying
    @Query("""
            update KnowledgeDocument d set d.status = com.resolveiq.enums.DocumentStatus.PENDING
            where d.status = com.resolveiq.enums.DocumentStatus.PROCESSING and d.updatedAt < :cutoff
            """)
    int releaseStale(Instant cutoff);

    @Query("""
            select d.id from KnowledgeDocument d
            where d.status = com.resolveiq.enums.DocumentStatus.PENDING and d.updatedAt < :cutoff
            """)
    List<UUID> findWaiting(Instant cutoff, Pageable pageable);
}
