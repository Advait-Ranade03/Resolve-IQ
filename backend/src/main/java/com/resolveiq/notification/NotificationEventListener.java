package com.resolveiq.notification;

import com.resolveiq.service.event.TicketEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/** Observer of ticket events. A failure here is logged and can never affect the ticket operation. */
@Slf4j
@Component
@RequiredArgsConstructor
public class NotificationEventListener {

    private final NotificationService notifications;
    private final EmailDispatcher emails;

    @Async("notificationExecutor")
    @TransactionalEventListener
    public void on(TicketEvent event) {
        try {
            if (notifications.process(event) > 0) {
                emails.dispatch();
            }
        } catch (RuntimeException e) {
            log.error("Could not create notifications for {}", event.key(), e);
        }
    }
}
