package com.resolveiq.rag;

import com.resolveiq.audit.AuditService;
import com.resolveiq.dto.KnowledgeDtos.DocumentDetail;
import com.resolveiq.dto.KnowledgeDtos.DocumentResponse;
import com.resolveiq.entity.KnowledgeDocument;
import com.resolveiq.enums.DocumentAudience;
import com.resolveiq.enums.DocumentStatus;
import com.resolveiq.enums.FileType;
import com.resolveiq.enums.TicketCategory;
import com.resolveiq.exception.BusinessRuleException;
import com.resolveiq.exception.InvalidRequestException;
import com.resolveiq.exception.ResourceNotFoundException;
import com.resolveiq.repository.KnowledgeDocumentRepository;
import com.resolveiq.repository.UserRepository;
import com.resolveiq.security.AuthenticatedUser;
import com.resolveiq.service.FileStorageService;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
@RequiredArgsConstructor
public class KnowledgeDocumentService {

    private final KnowledgeDocumentRepository documents;
    private final UserRepository users;
    private final DocumentTextExtractor extractor;
    private final ApplicationEventPublisher events;
    private final AuditService audit;

    @Transactional
    public DocumentResponse upload(MultipartFile file, String title, TicketCategory category, DocumentAudience audience,
                                   AuthenticatedUser actor) {
        String fileName = FileStorageService.safeName(file.getOriginalFilename());
        FileType type = extractor.typeOf(FileStorageService.extension(fileName));
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        String content = extractor.extract(bytes, type);
        KnowledgeDocument saved = documents.save(build(title, fileName, type, content, bytes.length, category, audience, actor.id()));
        events.publishEvent(new KnowledgeIndexingService.IndexingRequested(saved.getId()));
        audit.record(actor, "DOCUMENT_UPLOADED", "KnowledgeDocument", saved.getId(), saved.getTitle());
        return toResponse(saved);
    }

    private KnowledgeDocument build(String title, String fileName, FileType type, String content, long size,
                                    TicketCategory category, DocumentAudience audience, UUID uploaderId) {
        String name = title == null || title.isBlank() ? fileName.replaceFirst("\\.[^.]+$", "") : title.trim();
        if (name.length() > 200) {
            throw new InvalidRequestException("The title can be at most 200 characters");
        }
        String checksum = sha256(content);
        documents.findByChecksum(checksum).ifPresent(existing -> {
            throw new BusinessRuleException("This content is already in the knowledge base as \"%s\""
                    .formatted(existing.getTitle()));
        });
        return KnowledgeDocument.builder().title(name).fileName(fileName).fileType(type).category(category)
                .audience(audience).content(content).checksum(checksum).sizeBytes(size)
                .uploadedBy(users.getReferenceById(uploaderId)).build();
    }

    @Transactional(readOnly = true)
    public List<DocumentResponse> list(AuthenticatedUser user) {
        return documents.findSummaries(user.isStaff());
    }

    @Transactional(readOnly = true)
    public DocumentDetail get(UUID id, AuthenticatedUser user) {
        KnowledgeDocument d = load(id);
        if (!user.isStaff() && d.getAudience() != DocumentAudience.EVERYONE) {
            throw ResourceNotFoundException.of("Document", id);
        }
        return new DocumentDetail(toResponse(d), d.getContent());
    }

    @Transactional
    public DocumentResponse reindex(UUID id, AuthenticatedUser actor) {
        KnowledgeDocument d = load(id);
        if (d.getStatus() == DocumentStatus.PROCESSING) {
            throw new BusinessRuleException("This document is being indexed right now");
        }
        d.setStatus(DocumentStatus.PENDING);
        events.publishEvent(new KnowledgeIndexingService.IndexingRequested(id));
        audit.record(actor, "DOCUMENT_REINDEXED", "KnowledgeDocument", id, d.getTitle());
        return toResponse(d);
    }

    /** Chunks and vectors go with the document through ON DELETE CASCADE. */
    @Transactional
    public void delete(UUID id, AuthenticatedUser actor) {
        KnowledgeDocument d = load(id);
        documents.delete(d);
        audit.record(actor, "DOCUMENT_DELETED", "KnowledgeDocument", id, d.getTitle());
    }

    private KnowledgeDocument load(UUID id) {
        return documents.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Document", id));
    }

    private static DocumentResponse toResponse(KnowledgeDocument d) {
        return new DocumentResponse(d.getId(), d.getTitle(), d.getFileName(), d.getFileType(), d.getCategory(),
                d.getAudience(), d.getStatus(), d.getChunkCount(), d.getSizeBytes(), d.getErrorMessage(),
                d.getIndexedAt(), d.getCreatedAt());
    }

    public static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
