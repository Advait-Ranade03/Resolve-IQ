package com.resolveiq.rag;

import static org.assertj.core.api.Assertions.assertThat;

import com.resolveiq.rag.TextChunker.Chunk;
import java.util.List;
import org.junit.jupiter.api.Test;

class TextChunkerTest {

    private final TextChunker chunker = new TextChunker(200, 40);

    @Test
    void keepsSectionsApartAndRemembersTheirHeading() {
        List<Chunk> chunks = chunker.split("Intro text\n# First\nAlpha\n## Second\nBeta\n### Empty\n", "Guide");
        assertThat(chunks).containsExactly(new Chunk("Guide", "Intro text"), new Chunk("First", "Alpha"), new Chunk("Second", "Beta"));
    }

    @Test
    void splitsLongSectionsWithOverlapAndLosesNothing() {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 100; i++) {
            text.append("Sentence number").append(i).append(" here. ");
        }
        List<Chunk> chunks = chunker.split(text.toString(), "Guide");
        assertThat(chunks).hasSizeGreaterThan(5).allSatisfy(c -> assertThat(c.content().length()).isLessThanOrEqualTo(200));
        String all = String.join(" ", chunks.stream().map(Chunk::content).toList());
        for (int i = 0; i < 100; i++) {
            assertThat(all).contains("number" + i + " ");
        }
        assertThat(all.length()).isGreaterThan(text.length());
    }

    @Test
    void copesWithTextThatHasNoNaturalBreaks() {
        List<Chunk> chunks = chunker.split("x".repeat(1000), "Guide");
        assertThat(chunks.stream().mapToInt(c -> c.content().length()).sum()).isEqualTo(1000);
    }
}
