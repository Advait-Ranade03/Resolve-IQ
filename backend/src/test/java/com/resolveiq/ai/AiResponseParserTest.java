package com.resolveiq.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.resolveiq.enums.SupportTeam;
import com.resolveiq.enums.TicketCategory;
import com.resolveiq.enums.TicketPriority;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AiResponseParserTest {

    private static final String VALID = """
            {"category":"NETWORK","priority":"HIGH","severity":"MAJOR","keywords":["vpn","wifi","vpn"],
             "summary":"VPN drops","supportTeam":"NETWORK_OPERATIONS",
             "troubleshootingSteps":["Check the client version","Run rm -rf /var/cache"],"confidence":0.9}""";

    private final AiResponseParser parser = new AiResponseParser(new ObjectMapper(), new CommandSafetyFilter());

    @Test
    void readsAValidAnswerAndDropsDestructiveSteps() {
        TriageResult result = parser.parseTriage(VALID);
        assertThat(result.category()).isEqualTo(TicketCategory.NETWORK);
        assertThat(result.keywords()).containsExactly("vpn", "wifi");
        assertThat(result.troubleshootingSteps()).containsExactly("Check the client version");
    }

    @Test
    void toleratesCodeFencesThinkingAndInformalSpelling() {
        String messy = "<think>{maybe hardware?}</think>Here you go:\n```json\n"
                + VALID.replace("HIGH", "high").replace("NETWORK_OPERATIONS", "Network Operations").replace("0.9", "90") + "\n```";
        TriageResult result = parser.parseTriage(messy);
        assertThat(result.priority()).isEqualTo(TicketPriority.HIGH);
        assertThat(result.supportTeam()).isEqualTo(SupportTeam.NETWORK_OPERATIONS);
        assertThat(result.confidence()).isEqualTo(0.9);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "I cannot help with that", "{\"category\":", "{}"})
    void rejectsAnythingThatIsNotACompleteObject(String raw) {
        assertThatThrownBy(() -> parser.parseTriage(raw)).isInstanceOf(AiResponseException.class);
    }

    @Test
    void rejectsInventedCategoriesAndImpossibleConfidence() {
        assertThatThrownBy(() -> parser.parseTriage(VALID.replace("\"NETWORK\"", "\"COFFEE_MACHINE\"")))
                .isInstanceOf(AiResponseException.class).hasMessageContaining("COFFEE_MACHINE");
        assertThatThrownBy(() -> parser.parseTriage(VALID.replace("0.9", "-3"))).isInstanceOf(AiResponseException.class);
        assertThatThrownBy(() -> parser.parseTriage(VALID.replace("0.9", "\"high\""))).isInstanceOf(AiResponseException.class);
    }

    @Test
    void ignoresCitationsOfSourcesThatWereNeverSupplied() {
        AnswerResult result = parser.parseAnswer("{\"answered\":true,\"answer\":\"Do X [1]\",\"sourceNumbers\":[1,7,0,1]}", 3);
        assertThat(result.sourceNumbers()).containsExactly(1);
        assertThat(result.answered()).isTrue();
    }

    @Test
    void anAnswerWithoutAValidCitationIsNotAnAnswer() {
        assertThat(parser.parseAnswer("{\"answered\":true,\"answer\":\"Trust me\",\"sourceNumbers\":[9]}", 3).answered()).isFalse();
    }

    @Test
    void refusesADestructiveResolution() {
        String raw = "{\"summary\":\"s\",\"recommendedResolution\":\"DROP TABLE orders\",\"reasoning\":\"r\",\"confidence\":1}";
        assertThatThrownBy(() -> parser.parseResolution(raw, 0)).isInstanceOf(AiResponseException.class);
    }
}
