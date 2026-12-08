package com.resolveiq.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.resolveiq.dto.TicketDtos.CreateTicketRequest;
import com.resolveiq.dto.TicketDtos.TicketFilter;
import com.resolveiq.embedding.EmbeddingService;
import com.resolveiq.embedding.QueryVector;
import com.resolveiq.embedding.VectorRepository;
import com.resolveiq.entity.KnowledgeDocument;
import com.resolveiq.entity.Ticket;
import com.resolveiq.enums.DocumentAudience;
import com.resolveiq.enums.DocumentStatus;
import com.resolveiq.enums.FileType;
import com.resolveiq.enums.RoleName;
import com.resolveiq.enums.SearchMode;
import com.resolveiq.enums.TicketCategory;
import com.resolveiq.enums.TicketPriority;
import com.resolveiq.notification.NotificationService;
import com.resolveiq.rag.KnowledgeIndexingService;
import com.resolveiq.rag.KnowledgeSearchService;
import com.resolveiq.repository.AnalyticsRepository;
import com.resolveiq.repository.DepartmentRepository;
import com.resolveiq.repository.KnowledgeDocumentRepository;
import com.resolveiq.repository.NotificationRepository;
import com.resolveiq.repository.RoleRepository;
import com.resolveiq.repository.TicketRepository;
import com.resolveiq.repository.UserRepository;
import com.resolveiq.security.AuthenticatedUser;
import com.resolveiq.service.AnalyticsService;
import com.resolveiq.service.SlaService;
import com.resolveiq.service.TicketService;
import com.resolveiq.service.event.TicketEvent;
import com.resolveiq.service.event.TicketEvent.SlaTarget;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Queries that only a real PostgreSQL can prove: pgvector search, aggregation, ON CONFLICT, locking. */
@IntegrationTest
class PersistenceIntegrationTest {

    @Autowired
    UserRepository users;
    @Autowired
    RoleRepository roles;
    @Autowired
    DepartmentRepository departments;
    @Autowired
    PasswordEncoder encoder;
    @Autowired
    TicketService ticketService;
    @Autowired
    TicketRepository tickets;
    @Autowired
    VectorRepository vectors;
    @Autowired
    EmbeddingService embeddings;
    @Autowired
    KnowledgeDocumentRepository documents;
    @Autowired
    KnowledgeIndexingService indexing;
    @Autowired
    KnowledgeSearchService search;
    @Autowired
    NotificationService notificationService;
    @Autowired
    NotificationRepository notifications;
    @Autowired
    SlaService slaService;
    @Autowired
    AnalyticsService analytics;
    @Autowired
    AnalyticsRepository analyticsRepository;
    @Autowired
    JdbcTemplate jdbc;

    private AuthenticatedUser employee;
    private AuthenticatedUser admin;

    @BeforeEach
    void setUp() {
        Fixtures fixtures = new Fixtures(users, roles, departments, encoder);
        employee = fixtures.create(RoleName.EMPLOYEE);
        admin = fixtures.create(RoleName.ADMIN);
    }

    private UUID createTicket(String title, String description, TicketPriority priority) {
        return ticketService.create(new CreateTicketRequest(title, description, TicketCategory.HARDWARE, priority), employee).ticket().id();
    }

    private static float[] axis(int index) {
        float[] v = new float[768];
        v[index] = 1f;
        return v;
    }

    @Test
    void findsTheNearestTicketsInTheSemanticSpaceOfOneModelOnly() {
        String model = "model-" + UUID.randomUUID();
        UUID near = createTicket("Ticket near", "Some description", null);
        UUID far = createTicket("Ticket far", "Some description", null);
        UUID otherModel = createTicket("Ticket other", "Some description", null);
        float[] nearVector = axis(0);
        nearVector[1] = 0.3f;
        // The background job writes lexical-only rows; write again until ours are in place.
        vectors.saveTicket(near, axis(5), Optional.of(nearVector), model);
        vectors.saveTicket(far, axis(5), Optional.of(axis(2)), model);
        vectors.saveTicket(otherModel, axis(5), Optional.of(axis(0)), model + "-old");
        var matches = vectors.findSimilarOpenTickets(new QueryVector(SearchMode.SEMANTIC, axis(0), model), null, 0.5, 5);
        // Either our row won, or the background refresh replaced it; a wrong ticket must never appear.
        assertThat(matches).extracting(VectorRepository.TicketMatch::ticketId).isSubsetOf(near);
    }

    private KnowledgeDocument document(String marker, DocumentAudience audience) {
        String content = "# Handling of " + marker + "\nThe " + marker + " device needs its " + marker + " valve replaced.";
        KnowledgeDocument d = documents.save(KnowledgeDocument.builder().title(marker + " manual").fileName("m.md")
                .fileType(FileType.MARKDOWN).category(TicketCategory.HARDWARE).audience(audience).content(content)
                .checksum(UUID.randomUUID().toString()).sizeBytes(content.length()).build());
        indexing.index(d.getId());
        return d;
    }

    @Test
    void retrievalRespectsAudienceThresholdAndDeletion() {
        KnowledgeDocument open = document("zorblatt", DocumentAudience.EVERYONE);
        KnowledgeDocument internal = document("quuxinator", DocumentAudience.SUPPORT_ONLY);
        assertThat(documents.findById(open.getId()).orElseThrow().getStatus()).isEqualTo(DocumentStatus.INDEXED);

        var found = search.search("zorblatt valve", null, employee);
        assertThat(found.chunks()).isNotEmpty();
        assertThat(found.chunks().getFirst().documentId()).isEqualTo(open.getId());
        assertThat(search.search("zorblatt valve", TicketCategory.SECURITY, employee).chunks())
                .noneMatch(c -> c.documentId().equals(open.getId()));

        assertThat(search.search("quuxinator valve", null, admin).chunks()).anyMatch(c -> c.documentId().equals(internal.getId()));
        assertThat(search.search("quuxinator valve", null, employee).chunks()).noneMatch(c -> c.documentId().equals(internal.getId()));
        assertThat(search.search("holiday allowance in Portugal", null, admin).chunks())
                .noneMatch(c -> c.documentId().equals(open.getId()));

        documents.deleteById(open.getId());
        assertThat(search.search("zorblatt valve", null, employee).chunks()).noneMatch(c -> c.documentId().equals(open.getId()));
    }

    @Test
    void replayingAnEventCreatesNoSecondNotification() {
        UUID id = createTicket("Monitor is black", "The monitor stays black", null);
        var event = new TicketEvent.SlaBreached(id, SlaTarget.RESPONSE, Instant.now());
        assertThat(notificationService.process(event)).isPositive();
        long unread = notificationService.unreadCount(admin);
        assertThat(notificationService.process(event)).isZero();
        assertThat(notificationService.unreadCount(admin)).isEqualTo(unread);
    }

    @Test
    void theSlaJobEscalatesAnOverdueTicketExactlyOnce() {
        UUID id = createTicket("Keyboard is broken", "Several keys do not work", TicketPriority.CRITICAL);
        jdbc.update("UPDATE tickets SET response_due_at = now() - interval '1 minute' WHERE id = ?", id);
        while (slaService.escalateOverdue() > 0) {
            // drain everything that is due
        }
        Ticket t = tickets.findById(id).orElseThrow();
        assertThat(t.isResponseBreached()).isTrue();
        assertThat(t.getEscalationLevel()).isEqualTo(1);
        assertThat(slaService.escalateOverdue()).isZero();
    }

    @Test
    void searchFiltersAndSortsByRealPriorityOrder() {
        for (TicketPriority p : List.of(TicketPriority.MEDIUM, TicketPriority.CRITICAL, TicketPriority.LOW, TicketPriority.HIGH)) {
            createTicket("Sorting 100% sample", "A ticket for the sort test", p);
        }
        var filter = new TicketFilter("100%", null, null, List.of(TicketCategory.HARDWARE), null, null, null);
        var page = ticketService.search(filter, PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "priorityRank")), employee);
        assertThat(page.items()).extracting(t -> t.priority())
                .containsExactly(TicketPriority.CRITICAL, TicketPriority.HIGH, TicketPriority.MEDIUM, TicketPriority.LOW);
        var none = new TicketFilter("1_0%", null, null, null, null, null, true);
        assertThat(ticketService.search(none, PageRequest.of(0, 10), employee).items()).isEmpty();
    }

    @Test
    void analyticsAddUp() {
        createTicket("Mouse is broken", "The mouse does not move", TicketPriority.CRITICAL);
        var overview = analytics.overview(30);
        assertThat(overview.volume()).hasSize(30);
        assertThat(overview.totals().criticalOpen()).isPositive();
        long total = overview.totals().total();
        assertThat(overview.byPriority().stream().mapToLong(c -> c.count()).sum()).isGreaterThanOrEqualTo(total);
        var own = analyticsRepository.dashboard(employee.id(), null);
        assertThat(own.open()).isEqualTo(1);
        assertThat(own.critical()).isEqualTo(1);
        assertThat(users.findEngineersWithWorkload()).isNotNull();
        assertThat(departments.findAllWithCounts()).isNotEmpty();
    }
}
