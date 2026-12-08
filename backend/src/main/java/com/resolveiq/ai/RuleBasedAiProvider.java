package com.resolveiq.ai;

import com.resolveiq.enums.Severity;
import com.resolveiq.enums.SupportTeam;
import com.resolveiq.enums.TicketCategory;
import com.resolveiq.enums.TicketPriority;
import com.resolveiq.rag.RetrievedChunk;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import org.springframework.stereotype.Component;

/**
 * Deterministic keyword engine. It keeps triage, the resolution assistant and knowledge search useful
 * when no model is reachable. It only ever quotes documentation, never writes new claims, and caps its
 * own confidence so nobody mistakes it for the language model.
 */
@Component
public class RuleBasedAiProvider implements AiProvider {

    public static final String NAME = "rule-based";

    private static final double MAX_CONFIDENCE = 0.6;
    private static final Pattern LIST_ITEM = Pattern.compile("(?m)^\\s*(?:\\d+[.)]|[-*])\\s+(.{5,400})$");

    private record Rule(SupportTeam team, Map<String, Integer> terms, List<String> steps) {
    }

    private static final Map<TicketCategory, Rule> RULES = new EnumMap<>(Map.of(
            TicketCategory.NETWORK, new Rule(SupportTeam.NETWORK_OPERATIONS,
                    Map.ofEntries(Map.entry("vpn", 4), Map.entry("wi-fi", 4), Map.entry("wifi", 4), Map.entry("dns", 4),
                            Map.entry("network", 3), Map.entry("internet", 3), Map.entry("latency", 2),
                            Map.entry("router", 3), Map.entry("firewall", 2), Map.entry("packet loss", 3),
                            Map.entry("connection", 1), Map.entry("disconnect", 2)),
                    List.of("Confirm whether other users or sites are affected",
                            "Check the device's IP address, gateway and DNS settings",
                            "Test connectivity on another network, such as a mobile hotspot",
                            "Review gateway and VPN logs for the time of the failure")),
            TicketCategory.HARDWARE, new Rule(SupportTeam.DESKTOP_SUPPORT,
                    Map.ofEntries(Map.entry("laptop", 2), Map.entry("monitor", 4), Map.entry("printer", 4),
                            Map.entry("keyboard", 4), Map.entry("battery", 4), Map.entry("docking", 4),
                            Map.entry("screen", 2), Map.entry("overheating", 3), Map.entry("headset", 3),
                            Map.entry("webcam", 3), Map.entry("mouse", 3)),
                    List.of("Record the device model, serial number and warranty status",
                            "Check cables, power and connections, then restart the device",
                            "Try a known-good replacement part or port",
                            "Run the manufacturer's hardware diagnostics")),
            TicketCategory.SOFTWARE, new Rule(SupportTeam.APPLICATION_SUPPORT,
                    Map.ofEntries(Map.entry("application", 2), Map.entry("software", 3), Map.entry("crash", 3),
                            Map.entry("install", 2), Map.entry("outlook", 4), Map.entry("excel", 4),
                            Map.entry("teams", 2), Map.entry("licence", 3), Map.entry("license", 3),
                            Map.entry("update", 1), Map.entry("browser", 2), Map.entry("error message", 1)),
                    List.of("Capture the exact error message and application version",
                            "Check whether the problem started after an update",
                            "Restart the application and test with a clean profile or safe mode",
                            "Review the application's log files for the time of the error")),
            TicketCategory.DATABASE, new Rule(SupportTeam.DATABASE_ADMINISTRATION,
                    Map.ofEntries(Map.entry("database", 5), Map.entry("sql", 4), Map.entry("query", 3),
                            Map.entry("deadlock", 5), Map.entry("postgres", 5), Map.entry("oracle", 4),
                            Map.entry("connection pool", 5), Map.entry("replication", 4), Map.entry("index", 2),
                            Map.entry("backup", 2)),
                    List.of("Check active sessions, locks and connection counts",
                            "Compare the slow query's execution plan with the last known good one",
                            "Review recent schema, index and configuration changes",
                            "Check disk space and replication lag")),
            TicketCategory.SECURITY, new Rule(SupportTeam.SECURITY_OPERATIONS,
                    Map.ofEntries(Map.entry("phishing", 6), Map.entry("malware", 6), Map.entry("virus", 5),
                            Map.entry("ransomware", 7), Map.entry("suspicious", 4), Map.entry("breach", 4),
                            Map.entry("stolen", 4), Map.entry("hacked", 5), Map.entry("unauthorised", 4),
                            Map.entry("unauthorized", 4), Map.entry("spam", 3)),
                    List.of("Keep the original message, file or alert as evidence",
                            "Find out whether links were opened or credentials entered",
                            "Isolate the affected device from the network if compromise is suspected",
                            "Check for the same indicators across other accounts")),
            TicketCategory.ACCESS, new Rule(SupportTeam.IDENTITY_ACCESS,
                    Map.ofEntries(Map.entry("password", 4), Map.entry("login", 3), Map.entry("log in", 3),
                            Map.entry("sign in", 3), Map.entry("locked", 4), Map.entry("mfa", 5),
                            Map.entry("authenticator", 5), Map.entry("permission", 4), Map.entry("access", 2),
                            Map.entry("access denied", 3), Map.entry("account", 2), Map.entry("shared drive", 3)),
                    List.of("Verify the requester's identity through an approved channel",
                            "Check the account for lockout, expiry and MFA status",
                            "Review recent sign-in failures and their reason codes",
                            "Compare group membership with the role's standard access")),
            TicketCategory.DEPLOYMENT, new Rule(SupportTeam.PLATFORM_ENGINEERING,
                    Map.ofEntries(Map.entry("deploy", 5), Map.entry("pipeline", 5), Map.entry("jenkins", 5),
                            Map.entry("docker", 4), Map.entry("kubernetes", 5), Map.entry("build", 2),
                            Map.entry("release", 3), Map.entry("rollback", 4), Map.entry("staging", 3),
                            Map.entry("container", 3), Map.entry("ci/cd", 5)),
                    List.of("Identify the first failing pipeline step and read its log",
                            "Compare the change set with the last successful deployment",
                            "Check environment variables, secrets and image versions",
                            "Decide with the service owner whether a rollback is needed")),
            TicketCategory.OTHER, new Rule(SupportTeam.SERVICE_DESK, Map.of(),
                    List.of("Ask the requester what they expected and what happened instead",
                            "Establish when the problem started and what changed",
                            "Check whether anyone else is affected"))));

    private static final List<String> CRITICAL_TERMS = List.of("production down", "production is down", "outage",
            "all users", "everyone", "entire office", "entire team", "ransomware", "data breach", "whole company");
    private static final List<String> HIGH_TERMS = List.of("urgent", "blocked", "cannot work", "can't work", "deadline",
            "several people", "multiple users", "team is", "phishing", "malware", "production", "customers");
    private static final List<String> LOW_TERMS = List.of("request", "would like", "when possible", "minor", "cosmetic",
            "no rush", "question");

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public String model() {
        return "keyword-rules-v1";
    }

    @Override
    public TriageResult triage(TicketContext ticket) {
        String title = ticket.title().toLowerCase();
        String body = ticket.description().toLowerCase();
        Map<TicketCategory, Integer> scores = new EnumMap<>(TicketCategory.class);
        Set<String> keywords = new LinkedHashSet<>();
        RULES.forEach((category, rule) -> rule.terms().forEach((term, weight) -> {
            // A term in the title says more about the topic than one in passing.
            int hits = (containsTerm(title, term) ? 2 : 0) + (containsTerm(body, term) ? 1 : 0);
            if (hits > 0) {
                scores.merge(category, hits * weight, Integer::sum);
                keywords.add(term);
            }
        }));
        TicketCategory best = scores.entrySet().stream()
                .max(Map.Entry.<TicketCategory, Integer>comparingByValue()
                        .thenComparing(Map.Entry.comparingByKey(Comparator.reverseOrder())))
                .map(Map.Entry::getKey).orElse(TicketCategory.OTHER);
        int total = scores.values().stream().mapToInt(Integer::intValue).sum();
        double confidence = total == 0 ? 0.2
                : Math.min(MAX_CONFIDENCE, 0.25 + 0.35 * scores.get(best) / total + Math.min(total, 20) / 200.0);

        TicketPriority priority = priority(title + " " + body);
        Rule rule = RULES.get(best);
        return new TriageResult(best, priority, severity(priority), keywords.stream().limit(8).toList(),
                firstSentences(ticket), rule.team(), rule.steps(), Math.round(confidence * 100) / 100.0);
    }

    @Override
    public ResolutionResult resolve(TicketContext ticket, List<RetrievedChunk> evidence) {
        TriageResult triage = triage(ticket);
        if (evidence.isEmpty()) {
            return new ResolutionResult(triage.summary(),
                    List.of("Not enough information to name a likely cause"),
                    triage.troubleshootingSteps(),
                    "No matching documentation was found. Work through the general checks and record what you find.",
                    "This is a standard checklist for %s tickets. It is not backed by internal documentation."
                            .formatted(triage.category()),
                    List.of(), 0.2);
        }
        RetrievedChunk best = evidence.getFirst();
        List<String> documented = listItems(best.content());
        List<String> steps = documented.isEmpty() ? triage.troubleshootingSteps() : documented;
        return new ResolutionResult(triage.summary(),
                List.of("See \"%s\" in %s".formatted(best.heading(), best.documentTitle())),
                steps,
                "Follow the procedure in \"%s\" (%s) and confirm the result with the requester."
                        .formatted(best.documentTitle(), best.heading()),
                "The ticket text is closest to [1]. The steps are quoted from that document; "
                        + "no language model was involved.",
                IntStream.rangeClosed(1, Math.min(3, evidence.size())).boxed().toList(),
                Math.round(Math.min(MAX_CONFIDENCE, best.score()) * 100) / 100.0);
    }

    @Override
    public AnswerResult answer(String question, List<RetrievedChunk> evidence) {
        if (evidence.isEmpty()) {
            return new AnswerResult(false, "No relevant documentation was found.", List.of());
        }
        int count = Math.min(2, evidence.size());
        StringBuilder text = new StringBuilder(
                "The language model is not available, so here are the most relevant passages from the documentation:");
        for (int i = 0; i < count; i++) {
            text.append("\n\n").append(evidence.get(i).content().strip()).append(" [").append(i + 1).append(']');
        }
        return new AnswerResult(true, text.toString(), IntStream.rangeClosed(1, count).boxed().toList());
    }

    private static boolean containsTerm(String text, String term) {
        int at = text.indexOf(term);
        while (at >= 0) {
            // Must start at a word boundary; endings may vary ("deploy" matches "deployment").
            if (at == 0 || !Character.isLetterOrDigit(text.charAt(at - 1))) {
                return true;
            }
            at = text.indexOf(term, at + 1);
        }
        return false;
    }

    private static TicketPriority priority(String text) {
        if (CRITICAL_TERMS.stream().anyMatch(text::contains)) {
            return TicketPriority.CRITICAL;
        }
        if (HIGH_TERMS.stream().anyMatch(text::contains)) {
            return TicketPriority.HIGH;
        }
        return LOW_TERMS.stream().anyMatch(text::contains) ? TicketPriority.LOW : TicketPriority.MEDIUM;
    }

    private static Severity severity(TicketPriority priority) {
        return switch (priority) {
            case CRITICAL -> Severity.SEVERE;
            case HIGH -> Severity.MAJOR;
            case MEDIUM -> Severity.MODERATE;
            case LOW -> Severity.MINOR;
        };
    }

    private static String firstSentences(TicketContext ticket) {
        String text = ticket.title() + ". " + ticket.description().replaceAll("\\s+", " ").trim();
        if (text.length() <= 240) {
            return text;
        }
        int cut = text.lastIndexOf(' ', 237);
        return text.substring(0, cut > 0 ? cut : 237) + "...";
    }

    private static List<String> listItems(String content) {
        List<String> items = new ArrayList<>();
        Matcher matcher = LIST_ITEM.matcher(content);
        while (matcher.find() && items.size() < 8) {
            items.add(matcher.group(1).replace("**", "").replace("`", "").trim());
        }
        return items;
    }
}
