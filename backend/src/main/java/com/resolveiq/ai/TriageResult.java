package com.resolveiq.ai;

import com.resolveiq.enums.Severity;
import com.resolveiq.enums.SupportTeam;
import com.resolveiq.enums.TicketCategory;
import com.resolveiq.enums.TicketPriority;
import java.util.List;

public record TriageResult(TicketCategory category, TicketPriority priority, Severity severity, List<String> keywords,
                           String summary, SupportTeam supportTeam, List<String> troubleshootingSteps,
                           double confidence) {
}
