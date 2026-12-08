package com.resolveiq.service;

import com.resolveiq.entity.Ticket;
import com.resolveiq.entity.TicketHistory;
import com.resolveiq.entity.User;
import com.resolveiq.enums.HistoryAction;
import com.resolveiq.repository.TicketHistoryRepository;
import com.resolveiq.repository.UserRepository;
import com.resolveiq.security.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class TicketHistoryRecorder {

    private final TicketHistoryRepository repository;
    private final UserRepository users;

    /** Pass a null actor for actions the system took by itself. */
    public void record(Ticket ticket, AuthenticatedUser actor, HistoryAction action, Object oldValue, Object newValue) {
        // getReferenceById yields a proxy: only the foreign key is needed, so no SELECT is issued.
        User actorRef = actor == null ? null : users.getReferenceById(actor.id());
        repository.save(TicketHistory.builder().ticket(ticket).actor(actorRef).action(action)
                .oldValue(text(oldValue)).newValue(text(newValue)).build());
    }

    private static String text(Object value) {
        if (value == null) {
            return null;
        }
        String s = value.toString();
        return s.length() <= 500 ? s : s.substring(0, 497) + "...";
    }
}
