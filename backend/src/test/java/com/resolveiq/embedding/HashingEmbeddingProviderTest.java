package com.resolveiq.embedding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.resolveiq.embedding.EmbeddingProvider.Purpose;
import java.util.List;
import org.junit.jupiter.api.Test;

class HashingEmbeddingProviderTest {

    private final HashingEmbeddingProvider provider = new HashingEmbeddingProvider();

    private double similarity(String a, String b) {
        List<float[]> v = provider.embed(List.of(a, b), Purpose.DOCUMENT);
        double dot = 0;
        for (int i = 0; i < EmbeddingProvider.DIMENSIONS; i++) {
            dot += v.get(0)[i] * v.get(1)[i];
        }
        return dot;
    }

    @Test
    void identicalTextsHaveSimilarityOne() {
        assertThat(similarity("VPN drops on Wi-Fi", "vpn DROPS on wifi")).isCloseTo(1, within(1e-5));
    }

    @Test
    void ranksTheSameProblemAboveADifferentOne() {
        String vpn = "VPN disconnects every few minutes when working from home. The connection drops on Wi-Fi.";
        double same = similarity(vpn, "My VPN keeps dropping at home. It disconnects every few minutes on Wi-Fi.");
        double other = similarity(vpn, "The printer on the third floor is offline and nobody can print.");
        assertThat(same).isGreaterThan(0.35);
        assertThat(other).isLessThan(0.2);
    }

    @Test
    void textWithoutUsableWordsStillGivesAValidVector() {
        float[] vector = provider.embed(List.of("!!! the a"), Purpose.DOCUMENT).getFirst();
        assertThat(vector).hasSize(768);
        assertThat(vector[0]).isEqualTo(1f);
    }

    @Test
    void vectorTextFormatRoundTrips() {
        float[] vector = {0.5f, -1.25e-7f, 0f};
        assertThat(VectorRepository.parse(VectorRepository.literal(vector))).containsExactly(vector);
    }
}
