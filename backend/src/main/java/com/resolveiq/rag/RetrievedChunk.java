package com.resolveiq.rag;

import java.util.UUID;

public record RetrievedChunk(UUID documentId, String documentTitle, String heading, String content, double score) {
}
