package com.resolveiq.repository;

import com.resolveiq.entity.Notification;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface NotificationRepository extends JpaRepository<Notification, UUID> {

    Page<Notification> findByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable);

    Page<Notification> findByUserIdAndReadAtIsNullOrderByCreatedAtDesc(UUID userId, Pageable pageable);

    long countByUserIdAndReadAtIsNull(UUID userId);

    /** Returns 0 when this person was already notified about this event. */
    @Modifying
    @Query(value = """
            INSERT INTO notifications (id, user_id, ticket_id, type, title, message, dedup_key, email_status, created_at, updated_at)
            VALUES (gen_random_uuid(), :userId, :ticketId, :type, :title, :message, :dedupKey, :emailStatus, :now, :now)
            ON CONFLICT (user_id, dedup_key) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(UUID userId, UUID ticketId, String type, String title, String message, String dedupKey,
                       String emailStatus, Instant now);

    @Modifying
    @Query("update Notification n set n.readAt = :now where n.id = :id and n.user.id = :userId and n.readAt is null")
    int markRead(UUID id, UUID userId, Instant now);

    @Modifying
    @Query("update Notification n set n.readAt = :now where n.user.id = :userId and n.readAt is null")
    int markAllRead(UUID userId, Instant now);

    /** Rows to email. SKIP LOCKED plus the status change below keep two instances from sending the same one. */
    @Query(value = """
            SELECT id FROM notifications
            WHERE email_status = 'PENDING' OR (email_status = 'SENDING' AND updated_at < :staleBefore)
            ORDER BY created_at LIMIT :batch FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<UUID> lockUnsent(Instant staleBefore, int batch);

    @Modifying
    @Query("""
            update Notification n set n.emailStatus = com.resolveiq.enums.EmailStatus.SENDING,
                n.emailAttempts = n.emailAttempts + 1, n.updatedAt = :now
            where n.id in :ids
            """)
    void markSending(List<UUID> ids, Instant now);

    @EntityGraph(attributePaths = "user")
    List<Notification> findByIdIn(List<UUID> ids);

    @Modifying
    @Query("update Notification n set n.emailStatus = :status, n.updatedAt = :now where n.id = :id")
    void setEmailStatus(UUID id, com.resolveiq.enums.EmailStatus status, Instant now);
}
