package com.resolveiq.notification;

import com.resolveiq.config.AppProperties;
import com.resolveiq.entity.Notification;
import com.resolveiq.enums.EmailStatus;
import com.resolveiq.repository.NotificationRepository;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Sends queued emails: claim a batch in one short transaction, talk to the mail server without one,
 * record each result. Failures are retried by the maintenance job up to the configured limit.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EmailDispatcher {

    private static final int BATCH = 25;
    private static final Duration STALE_AFTER = Duration.ofMinutes(5);

    private final NotificationRepository notifications;
    private final JavaMailSender mailSender;
    private final AppProperties properties;
    private final TransactionTemplate transaction;
    private final Clock clock;

    public void dispatch() {
        if (!properties.mail().enabled()) {
            return;
        }
        List<Notification> batch = transaction.execute(tx -> {
            List<UUID> ids = notifications.lockUnsent(clock.instant().minus(STALE_AFTER), BATCH);
            if (ids.isEmpty()) {
                return List.of();
            }
            notifications.markSending(ids, clock.instant());
            return notifications.findByIdIn(ids);
        });
        for (Notification n : batch) {
            EmailStatus result = send(n);
            transaction.executeWithoutResult(tx -> notifications.setEmailStatus(n.getId(), result, clock.instant()));
        }
    }

    private EmailStatus send(Notification n) {
        try {
            SimpleMailMessage mail = new SimpleMailMessage();
            mail.setFrom(properties.mail().from());
            mail.setTo(n.getUser().getEmail());
            mail.setSubject("[%s] %s".formatted(properties.organizationName(), n.getTitle()));
            mail.setText("Hello %s,%n%n%s%n%s%n%nOpen the ticket: %s/tickets/%s%n".formatted(n.getUser().getFullName(),
                    n.getTitle(), n.getMessage(), properties.frontendUrl(), n.getTicketId()));
            mailSender.send(mail);
            return EmailStatus.SENT;
        } catch (MailException e) {
            boolean giveUp = n.getEmailAttempts() >= properties.mail().maxAttempts();
            log.warn("Email for notification {} failed (attempt {}{}): {}", n.getId(), n.getEmailAttempts(),
                    giveUp ? ", giving up" : "", e.getMessage());
            return giveUp ? EmailStatus.FAILED : EmailStatus.PENDING;
        }
    }
}
