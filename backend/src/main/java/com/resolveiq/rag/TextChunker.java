package com.resolveiq.rag;

import com.resolveiq.config.AppProperties;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Splits a document into passages small enough to embed precisely and large enough to make sense on
 * their own. Sections are never mixed; long sections are cut at paragraph, line or sentence ends, and
 * neighbouring chunks overlap so a fact on a boundary is found from either side.
 */
@Component
public class TextChunker {

    private static final Pattern HEADING = Pattern.compile("^#{1,6}\\s+(.+?)\\s*#*$");
    private static final List<String> BREAKS = List.of("\n\n", "\n", ". ", " ");

    private final int size;
    private final int overlap;

    @Autowired
    public TextChunker(AppProperties properties) {
        this(properties.rag().chunkSize(), properties.rag().chunkOverlap());
    }

    TextChunker(int size, int overlap) {
        if (overlap >= size / 2) {
            throw new IllegalArgumentException("Chunk overlap must be less than half the chunk size");
        }
        this.size = size;
        this.overlap = overlap;
    }

    public record Chunk(String heading, String content) {
    }

    public List<Chunk> split(String text, String documentTitle) {
        List<Chunk> chunks = new ArrayList<>();
        String heading = documentTitle;
        StringBuilder section = new StringBuilder();
        for (String line : text.split("\n", -1)) {
            Matcher matcher = HEADING.matcher(line);
            if (matcher.matches()) {
                addSection(chunks, heading, section.toString());
                section.setLength(0);
                heading = matcher.group(1).length() <= 300 ? matcher.group(1) : matcher.group(1).substring(0, 300);
            } else {
                section.append(line).append('\n');
            }
        }
        addSection(chunks, heading, section.toString());
        return chunks;
    }

    private void addSection(List<Chunk> target, String heading, String raw) {
        String text = raw.strip();
        int start = 0;
        while (start < text.length()) {
            int end = Math.min(text.length(), start + size);
            if (end < text.length()) {
                end = breakBefore(text, start, end);
            }
            String content = text.substring(start, end).strip();
            if (!content.isEmpty()) {
                target.add(new Chunk(heading, content));
            }
            if (end == text.length()) {
                return;
            }
            // Step back for the overlap, then forward to a word start. Always ends up past `start`.
            int next = end - overlap;
            int space = text.indexOf(' ', next);
            start = space > 0 && space < end ? space + 1 : end;
        }
    }

    /** The best natural break in the second half of the window, or a hard cut if there is none. */
    private static int breakBefore(String text, int start, int limit) {
        int earliest = start + (limit - start) / 2;
        for (String separator : BREAKS) {
            int at = text.lastIndexOf(separator, limit - separator.length());
            if (at >= earliest) {
                return at + separator.length();
            }
        }
        return limit;
    }
}
