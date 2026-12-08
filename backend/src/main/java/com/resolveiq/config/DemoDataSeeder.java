package com.resolveiq.config;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.resolveiq.ai.RuleBasedAiProvider;
import com.resolveiq.ai.TicketContext;
import com.resolveiq.ai.TriageResult;
import com.resolveiq.embedding.TicketEmbeddingService;
import com.resolveiq.entity.AiFeedback;
import com.resolveiq.entity.AiRecommendation;
import com.resolveiq.entity.Department;
import com.resolveiq.entity.KnowledgeDocument;
import com.resolveiq.entity.Ticket;
import com.resolveiq.entity.TicketComment;
import com.resolveiq.entity.TicketHistory;
import com.resolveiq.entity.User;
import com.resolveiq.enums.DocumentAudience;
import com.resolveiq.enums.FileType;
import com.resolveiq.enums.HistoryAction;
import com.resolveiq.enums.RecommendationDecision;
import com.resolveiq.enums.RecommendationStatus;
import com.resolveiq.enums.RecommendationType;
import com.resolveiq.enums.RoleName;
import com.resolveiq.enums.SupportTeam;
import com.resolveiq.enums.TicketCategory;
import com.resolveiq.enums.TicketPriority;
import com.resolveiq.enums.TicketStatus;
import com.resolveiq.rag.KnowledgeDocumentService;
import com.resolveiq.rag.KnowledgeIndexingService;
import com.resolveiq.repository.AiFeedbackRepository;
import com.resolveiq.repository.AiRecommendationRepository;
import com.resolveiq.repository.DepartmentRepository;
import com.resolveiq.repository.KnowledgeDocumentRepository;
import com.resolveiq.repository.RoleRepository;
import com.resolveiq.repository.TicketCategoryConfigRepository;
import com.resolveiq.repository.TicketCommentRepository;
import com.resolveiq.repository.TicketHistoryRepository;
import com.resolveiq.repository.TicketRepository;
import com.resolveiq.repository.UserRepository;
import com.resolveiq.service.SlaService;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Fills an empty database with a believable month of work. Runs only when DEMO_DATA is on and never
 * touches a database that already has users.
 */
@Slf4j
@Component
@Order(0)
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.demo.enabled", havingValue = "true")
public class DemoDataSeeder implements ApplicationRunner {

    private static final String DOMAIN = "@northwind.example";

    private final AppProperties properties;
    private final UserRepository users;
    private final RoleRepository roles;
    private final DepartmentRepository departments;
    private final TicketRepository tickets;
    private final TicketCommentRepository comments;
    private final TicketHistoryRepository history;
    private final TicketCategoryConfigRepository categories;
    private final AiRecommendationRepository recommendations;
    private final AiFeedbackRepository feedback;
    private final KnowledgeDocumentRepository documents;
    private final KnowledgeIndexingService indexing;
    private final TicketEmbeddingService ticketEmbeddings;
    private final RuleBasedAiProvider rules;
    private final SlaService sla;
    private final PasswordEncoder passwordEncoder;
    private final ObjectMapper mapper;
    private final TransactionTemplate transaction;

    record DemoTicket(String title, String description, TicketCategory category, TicketPriority priority,
                      TicketStatus status, String requester, String assignee, int hoursAgo, Integer responseMinutes,
                      Integer resolutionMinutes, String resolution, List<List<Object>> comments,
                      RecommendationDecision decision) {
    }

    private record DemoDocument(String file, String title, TicketCategory category, DocumentAudience audience) {
    }

    private static final List<DemoDocument> DOCUMENTS = List.of(
            new DemoDocument("vpn-troubleshooting.md", "VPN Connection Guide", TicketCategory.NETWORK, DocumentAudience.EVERYONE),
            new DemoDocument("password-and-mfa.md", "Password and MFA Self-Service", TicketCategory.ACCESS, DocumentAudience.EVERYONE),
            new DemoDocument("printer-guide.md", "Office Printer Guide", TicketCategory.HARDWARE, DocumentAudience.EVERYONE),
            new DemoDocument("laptop-and-software.md", "Laptop and Software Help", TicketCategory.SOFTWARE, DocumentAudience.EVERYONE),
            new DemoDocument("phishing-response.md", "Phishing and Suspicious Email", TicketCategory.SECURITY, DocumentAudience.EVERYONE),
            new DemoDocument("security-incident-runbook.md", "Security Incident Runbook", TicketCategory.SECURITY, DocumentAudience.SUPPORT_ONLY),
            new DemoDocument("database-runbook.md", "Database Operations Runbook", TicketCategory.DATABASE, DocumentAudience.SUPPORT_ONLY),
            new DemoDocument("deployment-guide.md", "Deployment and Rollback Guide", TicketCategory.DEPLOYMENT, DocumentAudience.EVERYONE));

    @Override
    public void run(ApplicationArguments args) {
        if (users.count() > 0) {
            return;
        }
        String password = properties.demo().password();
        if (password == null || password.isBlank()) {
            throw new IllegalStateException("DEMO_DATA is enabled but DEMO_PASSWORD is not set");
        }
        List<UUID> documentIds = transaction.execute(tx -> {
            Map<String, User> people = createPeople(password);
            List<DemoTicket> demo = read("demo/tickets.json", new TypeReference<>() { });
            // Oldest first, so ticket numbers rise with time.
            demo.stream().sorted(Comparator.comparingInt(DemoTicket::hoursAgo).reversed())
                    .forEach(t -> createTicket(t, people));
            return createDocuments(people.get("admin"));
        });
        documentIds.forEach(indexing::index);
        ticketEmbeddings.backfill();
        log.info("Demo data created: {} users, {} tickets, {} documents", users.count(), tickets.count(), documentIds.size());
    }

    private Map<String, User> createPeople(String password) {
        Department it = department("IT Operations", "Runs the service desk and internal infrastructure");
        Department engineering = department("Engineering", "Builds and operates the company's products");
        Department finance = department("Finance", "Accounting, controlling and payroll");
        String hash = passwordEncoder.encode(password);
        Map<String, User> people = new HashMap<>();
        people.put("admin", user("Alex Morgan", "admin", "IT Manager", RoleName.ADMIN, null, it, hash));
        people.put("priya", user("Priya Nair", "priya.nair", "Support Engineer", RoleName.SUPPORT_ENGINEER,
                SupportTeam.DESKTOP_SUPPORT, it, hash));
        people.put("daniel", user("Daniel Kim", "daniel.kim", "Senior Support Engineer", RoleName.SUPPORT_ENGINEER,
                SupportTeam.PLATFORM_ENGINEERING, it, hash));
        people.put("maya", user("Maya Patel", "maya.patel", "Software Engineer", RoleName.EMPLOYEE, null, engineering, hash));
        people.put("sam", user("Sam Okafor", "sam.okafor", "Product Owner", RoleName.EMPLOYEE, null, engineering, hash));
        people.put("tom", user("Tom Becker", "tom.becker", "QA Engineer", RoleName.EMPLOYEE, null, engineering, hash));
        people.put("elena", user("Elena Rossi", "elena.rossi", "Accountant", RoleName.EMPLOYEE, null, finance, hash));
        people.put("omar", user("Omar Haddad", "omar.haddad", "Financial Controller", RoleName.EMPLOYEE, null, finance, hash));
        return people;
    }

    private Department department(String name, String description) {
        return departments.save(Department.builder().name(name).description(description).build());
    }

    private User user(String name, String login, String job, RoleName role, SupportTeam team, Department department, String hash) {
        return users.save(User.builder().fullName(name).email(login + DOMAIN).jobTitle(job).supportTeam(team)
                .department(department).passwordHash(hash).roles(new HashSet<>(Set.of(roles.findByName(role)))).build());
    }

    private void createTicket(DemoTicket d, Map<String, User> people) {
        Instant created = Instant.now().minus(Duration.ofHours(d.hoursAgo()));
        User requester = people.get(d.requester());
        User assignee = d.assignee() == null ? null : people.get(d.assignee());
        Ticket t = Ticket.builder().ticketNumber(tickets.nextTicketNumber()).title(d.title()).description(d.description())
                .category(d.category()).priority(d.priority()).status(d.status())
                .supportTeam(categories.findByCode(d.category()).orElseThrow().getDefaultTeam())
                .requester(requester).assignee(assignee).department(requester.getDepartment())
                .resolutionNotes(d.resolution()).build();
        t.setCreatedAt(created);
        sla.startClock(t, created);

        Instant responded = d.responseMinutes() == null ? null : created.plus(Duration.ofMinutes(d.responseMinutes()));
        t.setFirstRespondedAt(responded);
        t.setResponseBreached(responded != null && responded.isAfter(t.getResponseDueAt()));
        if (d.resolutionMinutes() != null) {
            t.setResolvedAt(created.plus(Duration.ofMinutes(d.resolutionMinutes())));
            t.setResolutionBreached(t.getResolvedAt().isAfter(t.getResolutionDueAt()));
            if (d.status() == TicketStatus.CLOSED) {
                t.setClosedAt(t.getResolvedAt().plus(Duration.ofHours(4)));
            }
        }
        if (t.isResponseBreached() || t.isResolutionBreached()) {
            t.setEscalationLevel(1);
        }
        if (d.status() == TicketStatus.WAITING_FOR_USER && responded != null) {
            t.setWaitingSince(responded);
        }
        if (d.status() == TicketStatus.REOPENED) {
            sla.restartResolutionClock(t, Instant.now().minus(Duration.ofHours(5)));
        }
        tickets.save(t);

        record(t, requester, HistoryAction.CREATED, null, t.reference(), created);
        addRecommendation(t, d, assignee == null ? people.get("priya") : assignee, created);
        addLifecycle(t, d, requester, assignee, created, responded);
        addComments(t, d, people, responded == null ? created : responded);
    }

    private void addLifecycle(Ticket t, DemoTicket d, User requester, User assignee, Instant created, Instant responded) {
        if (d.decision() != null) {
            record(t, assignee, HistoryAction.STATUS_CHANGED, TicketStatus.OPEN, TicketStatus.TRIAGED, created.plusSeconds(180));
        }
        if (assignee == null) {
            return;
        }
        record(t, assignee, HistoryAction.ASSIGNED, null, assignee.getFullName(), created.plusSeconds(240));
        record(t, assignee, HistoryAction.STATUS_CHANGED, TicketStatus.TRIAGED, TicketStatus.ASSIGNED, created.plusSeconds(241));
        if (responded != null) {
            record(t, assignee, HistoryAction.STATUS_CHANGED, TicketStatus.ASSIGNED, TicketStatus.IN_PROGRESS, responded);
        }
        switch (d.status()) {
            case WAITING_FOR_USER -> record(t, assignee, HistoryAction.STATUS_CHANGED, TicketStatus.IN_PROGRESS,
                    TicketStatus.WAITING_FOR_USER, responded.plusSeconds(60));
            case RESOLVED, CLOSED -> {
                record(t, assignee, HistoryAction.STATUS_CHANGED, TicketStatus.IN_PROGRESS, TicketStatus.RESOLVED, t.getResolvedAt());
                if (d.status() == TicketStatus.CLOSED) {
                    record(t, assignee, HistoryAction.STATUS_CHANGED, TicketStatus.RESOLVED, TicketStatus.CLOSED, t.getClosedAt());
                }
            }
            case REOPENED -> {
                record(t, assignee, HistoryAction.STATUS_CHANGED, TicketStatus.IN_PROGRESS, TicketStatus.RESOLVED,
                        t.getSlaStartedAt().minus(Duration.ofHours(14)));
                record(t, requester, HistoryAction.STATUS_CHANGED, TicketStatus.RESOLVED, TicketStatus.REOPENED, t.getSlaStartedAt());
            }
            default -> {
                // Nothing beyond the steps recorded above.
            }
        }
    }

    private void addComments(Ticket t, DemoTicket d, Map<String, User> people, Instant start) {
        if (d.comments() == null) {
            return;
        }
        Instant at = t.getStatus() == TicketStatus.REOPENED ? t.getSlaStartedAt() : start;
        for (List<Object> c : d.comments()) {
            TicketComment comment = TicketComment.builder().ticket(t).author(people.get((String) c.get(0)))
                    .body((String) c.get(1)).internal((Boolean) c.get(2)).build();
            comment.setCreatedAt(at);
            comments.save(comment);
            at = at.plus(Duration.ofMinutes(6));
        }
    }

    /** Analysed by the real rule-based engine and labelled as such, not invented model output. */
    private void addRecommendation(Ticket t, DemoTicket d, User reviewer, Instant created) {
        TriageResult result = rules.triage(new TicketContext(t.getTitle(), t.getDescription()));
        RecommendationDecision decision = d.decision() == null ? RecommendationDecision.PENDING : d.decision();
        if (decision == RecommendationDecision.ACCEPTED
                && (result.category() != t.getCategory() || result.priority() != t.getPriority())) {
            decision = RecommendationDecision.EDITED; // the ticket shows that a person decided otherwise
        }
        AiRecommendation r = AiRecommendation.builder().ticket(t).type(RecommendationType.TRIAGE)
                .status(RecommendationStatus.COMPLETED).decision(decision)
                .suggestedCategory(result.category()).suggestedPriority(result.priority()).severity(result.severity())
                .suggestedTeam(result.supportTeam()).summary(result.summary()).keywords(result.keywords())
                .troubleshootingSteps(result.troubleshootingSteps()).confidence(result.confidence())
                .provider(rules.name()).model(rules.model()).attempts(1).latencyMs(1L).build();
        r.setCreatedAt(created.plusSeconds(5));
        recommendations.save(r);
        if (decision != RecommendationDecision.PENDING) {
            AiFeedback f = AiFeedback.builder().recommendation(r).user(reviewer).decision(decision)
                    .editedContent(decision == RecommendationDecision.EDITED ? "category=%s, priority=%s, team=%s"
                            .formatted(t.getCategory(), t.getPriority(), t.getSupportTeam()) : null).build();
            f.setCreatedAt(created.plusSeconds(170));
            feedback.save(f);
            record(t, reviewer, HistoryAction.valueOf("AI_" + decision), null, RecommendationType.TRIAGE, created.plusSeconds(170));
        }
    }

    private void record(Ticket t, User actor, HistoryAction action, Object from, Object to, Instant at) {
        TicketHistory h = TicketHistory.builder().ticket(t).actor(actor).action(action)
                .oldValue(from == null ? null : from.toString()).newValue(to == null ? null : to.toString()).build();
        h.setCreatedAt(at);
        history.save(h);
    }

    private List<UUID> createDocuments(User admin) {
        return DOCUMENTS.stream().map(d -> {
            String content = text("demo/knowledge/" + d.file());
            return documents.save(KnowledgeDocument.builder().title(d.title()).fileName(d.file())
                    .fileType(FileType.MARKDOWN).category(d.category()).audience(d.audience()).content(content)
                    .checksum(KnowledgeDocumentService.sha256(content))
                    .sizeBytes(content.getBytes(StandardCharsets.UTF_8).length).uploadedBy(admin).build()).getId();
        }).collect(Collectors.toList());
    }

    private <T> T read(String path, TypeReference<T> type) {
        try {
            return mapper.readValue(text(path), type);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String text(String path) {
        try {
            return new ClassPathResource(path).getContentAsString(StandardCharsets.UTF_8).trim();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
