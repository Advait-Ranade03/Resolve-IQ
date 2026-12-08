package com.resolveiq.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.resolveiq.enums.TicketCategory;
import com.resolveiq.enums.TicketPriority;
import com.resolveiq.rag.RetrievedChunk;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RuleBasedAiProviderTest {

    private final RuleBasedAiProvider provider = new RuleBasedAiProvider();

    @ParameterizedTest
    @CsvSource({
            "VPN disconnects,The VPN drops on my Wi-Fi,NETWORK",
            "Printer offline,The printer on floor 3 does not react,HARDWARE",
            "Account locked,I forgot my password,ACCESS",
            "Strange email,This looks like phishing,SECURITY",
            "Deployment failed,The pipeline stops at the docker step,DEPLOYMENT",
            "Query is slow,The database needs minutes for this SQL,DATABASE",
            "Lunch menu,What is for lunch today,OTHER"})
    void classifiesTypicalTickets(String title, String description, TicketCategory expected) {
        TriageResult result = provider.triage(new TicketContext(title, description));
        assertThat(result.category()).isEqualTo(expected);
        assertThat(result.confidence()).isBetween(0.0, 0.6);
        assertThat(result.troubleshootingSteps()).isNotEmpty();
    }

    @Test
    void recognisesWideImpact() {
        assertThat(provider.triage(new TicketContext("Outage", "The website is down for all users")).priority())
                .isEqualTo(TicketPriority.CRITICAL);
    }

    @Test
    void quotesStepsFromTheBestDocument() {
        RetrievedChunk chunk = new RetrievedChunk(UUID.randomUUID(), "VPN Guide", "Disconnects",
                "Intro\n1. Check the client version.\n2. Update the client.", 0.7);
        ResolutionResult result = provider.resolve(new TicketContext("VPN", "drops"), List.of(chunk));
        assertThat(result.troubleshootingSteps()).containsExactly("Check the client version.", "Update the client.");
        assertThat(result.sourceNumbers()).containsExactly(1);
    }

    @Test
    void admitsWhenNoDocumentationExists() {
        ResolutionResult result = provider.resolve(new TicketContext("VPN", "drops"), List.of());
        assertThat(result.sourceNumbers()).isEmpty();
        assertThat(result.reasoning()).contains("not backed by internal documentation");
    }
}
