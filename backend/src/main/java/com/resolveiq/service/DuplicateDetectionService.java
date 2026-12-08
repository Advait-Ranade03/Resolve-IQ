package com.resolveiq.service;

import com.resolveiq.dto.AiDtos.DuplicateCandidate;
import com.resolveiq.dto.AiDtos.DuplicateCheckRequest;
import com.resolveiq.dto.AiDtos.DuplicatePair;
import com.resolveiq.dto.AiDtos.DuplicatePairsResponse;
import com.resolveiq.dto.AiDtos.DuplicateResponse;
import com.resolveiq.dto.AnalyticsDtos.RecurringIncident;
import com.resolveiq.embedding.EmbeddingProvider.Purpose;
import com.resolveiq.embedding.EmbeddingService;
import com.resolveiq.embedding.QueryVector;
import com.resolveiq.embedding.QueryVectorService;
import com.resolveiq.embedding.TicketEmbeddingService;
import com.resolveiq.embedding.VectorRepository;
import com.resolveiq.embedding.VectorRepository.Table;
import com.resolveiq.embedding.VectorRepository.TicketMatch;
import com.resolveiq.embedding.VectorRepository.TicketPair;
import com.resolveiq.entity.Ticket;
import com.resolveiq.enums.SearchMode;
import com.resolveiq.repository.TicketRepository;
import com.resolveiq.security.AuthenticatedUser;
import com.resolveiq.security.TicketAccessPolicy;
import com.resolveiq.service.SettingsService.Setting;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Finds tickets that describe the same problem. It only reports; linking is a human decision. */
@Service
@RequiredArgsConstructor
public class DuplicateDetectionService {

    private static final int TOP = 5;
    private static final int PAIR_WINDOW = 500;

    private final QueryVectorService queryVectors;
    private final EmbeddingService embeddings;
    private final VectorRepository vectors;
    private final TicketRepository tickets;
    private final TicketService ticketService;
    private final TicketAccessPolicy access;
    private final SettingsService settings;

    /** Checks text that has not been submitted yet. */
    public DuplicateResponse check(DuplicateCheckRequest request, AuthenticatedUser user) {
        QueryVector vector = queryVectors.forText(
                TicketEmbeddingService.text(request.title(), request.description()), Purpose.DOCUMENT, Table.TICKETS);
        return search(vector, null, user);
    }

    public DuplicateResponse findFor(UUID ticketId, AuthenticatedUser user) {
        Ticket ticket = ticketService.loadVisible(ticketId, user);
        SearchMode mode = queryVectors.modeFor(Table.TICKETS);
        String model = mode == SearchMode.SEMANTIC ? embeddings.semanticModel() : null;
        // Normally stored already; computed on the spot in the seconds before the background job is done.
        Optional<float[]> stored = vectors.findTicketVector(ticketId, mode, model);
        QueryVector vector = stored.map(v -> new QueryVector(mode, v, model)).orElseGet(() -> queryVectors.forText(
                TicketEmbeddingService.text(ticket.getTitle(), ticket.getDescription()), Purpose.DOCUMENT, Table.TICKETS));
        return search(vector, ticketId, user);
    }

    private DuplicateResponse search(QueryVector vector, UUID excludeId, AuthenticatedUser user) {
        double threshold = threshold(vector.mode());
        List<TicketMatch> matches = vectors.findSimilarOpenTickets(vector, excludeId, threshold, TOP);
        Map<UUID, Ticket> byId = load(matches.stream().map(TicketMatch::ticketId).toList());
        return new DuplicateResponse(vector.mode(), threshold, matches.stream()
                .filter(m -> byId.containsKey(m.ticketId()))
                .map(m -> candidate(byId.get(m.ticketId()), m.similarity(), user)).toList());
    }

    /** Overview for support staff: which open tickets resemble each other. */
    public DuplicatePairsResponse openPairs(AuthenticatedUser staff) {
        SearchMode mode = queryVectors.modeFor(Table.TICKETS);
        double threshold = threshold(mode);
        List<TicketPair> pairs = vectors.findSimilarPairs(mode, embeddings.semanticModel(), true, 365, threshold,
                PAIR_WINDOW, 50);
        Map<UUID, Ticket> byId = load(pairs.stream()
                .flatMap(p -> Stream.of(p.firstId(), p.secondId())).distinct().toList());
        return new DuplicatePairsResponse(mode, threshold, pairs.stream()
                .filter(p -> byId.containsKey(p.firstId()) && byId.containsKey(p.secondId()))
                .map(p -> {
                    Ticket a = byId.get(p.firstId());
                    Ticket b = byId.get(p.secondId());
                    return new DuplicatePair(candidate(a, p.similarity(), staff), candidate(b, p.similarity(), staff),
                            p.similarity(), isLinked(a, b) || isLinked(b, a));
                }).toList());
    }

    /**
     * Groups similar tickets of the period, finished ones included. Greedy clustering: the ticket with
     * the most look-alikes becomes a group's representative and its members are not counted again.
     */
    public List<RecurringIncident> recurringIncidents(int days) {
        SearchMode mode = queryVectors.modeFor(Table.TICKETS);
        Map<UUID, Set<UUID>> neighbours = new HashMap<>();
        for (TicketPair p : vectors.findSimilarPairs(mode, embeddings.semanticModel(), false, days, threshold(mode),
                PAIR_WINDOW, 2000)) {
            neighbours.computeIfAbsent(p.firstId(), k -> new HashSet<>()).add(p.secondId());
            neighbours.computeIfAbsent(p.secondId(), k -> new HashSet<>()).add(p.firstId());
        }
        Set<UUID> grouped = new HashSet<>();
        Map<UUID, Integer> sizes = new HashMap<>();
        neighbours.entrySet().stream()
                .sorted(Comparator.comparingInt((Map.Entry<UUID, Set<UUID>> e) -> -e.getValue().size())
                        .thenComparing(Map.Entry::getKey))
                .forEach(e -> {
                    if (grouped.contains(e.getKey())) {
                        return;
                    }
                    Set<UUID> members = e.getValue().stream().filter(id -> !grouped.contains(id))
                            .collect(Collectors.toSet());
                    if (!members.isEmpty()) {
                        grouped.add(e.getKey());
                        grouped.addAll(members);
                        sizes.put(e.getKey(), members.size() + 1);
                    }
                });
        Map<UUID, Ticket> byId = load(List.copyOf(sizes.keySet()));
        return byId.values().stream()
                .map(t -> new RecurringIncident(t.getId(), t.reference(), t.getTitle(), t.getCategory(), sizes.get(t.getId())))
                .sorted(Comparator.comparingLong(RecurringIncident::occurrences).reversed()
                        .thenComparing(RecurringIncident::reference))
                .limit(6).toList();
    }

    private DuplicateCandidate candidate(Ticket t, double similarity, AuthenticatedUser user) {
        boolean visible = access.canView(user, t);
        return new DuplicateCandidate(visible ? t.getId() : null, t.reference(), visible ? t.getTitle() : null,
                t.getStatus(), t.getPriority(), t.getCategory(), similarity, t.getCreatedAt());
    }

    private Map<UUID, Ticket> load(List<UUID> ids) {
        return ids.isEmpty() ? Map.of() : tickets.findByIdIn(ids).stream()
                .collect(Collectors.toMap(Ticket::getId, Function.identity()));
    }

    private static boolean isLinked(Ticket a, Ticket b) {
        return a.getDuplicateOf() != null && a.getDuplicateOf().getId().equals(b.getId());
    }

    private double threshold(SearchMode mode) {
        return settings.get(mode == SearchMode.SEMANTIC
                ? Setting.DUPLICATE_SEMANTIC_THRESHOLD : Setting.DUPLICATE_LEXICAL_THRESHOLD);
    }
}
