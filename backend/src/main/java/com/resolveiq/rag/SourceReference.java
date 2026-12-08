package com.resolveiq.rag;

import java.util.UUID;

/** A citation: which document chunk supported an answer, and how closely it matched. */
public record SourceReference(int number, UUID documentId, String documentTitle, String heading,
                              String excerpt, double score) {
}
