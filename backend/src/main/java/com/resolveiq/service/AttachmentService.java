package com.resolveiq.service;

import com.resolveiq.dto.TicketDtos.AttachmentResponse;
import com.resolveiq.entity.Ticket;
import com.resolveiq.entity.TicketAttachment;
import com.resolveiq.enums.HistoryAction;
import com.resolveiq.enums.TicketStatus;
import com.resolveiq.exception.BusinessRuleException;
import com.resolveiq.exception.InvalidRequestException;
import com.resolveiq.exception.ResourceNotFoundException;
import com.resolveiq.mapper.TicketMapper;
import com.resolveiq.repository.TicketAttachmentRepository;
import com.resolveiq.repository.UserRepository;
import com.resolveiq.security.AuthenticatedUser;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

@Service
@RequiredArgsConstructor
public class AttachmentService {

    private static final int MAX_PER_TICKET = 10;

    /** Allow-list. The type is derived from the extension; the browser's claim is not trusted. */
    private static final Map<String, String> CONTENT_TYPES = Map.of(
            "png", "image/png", "jpg", "image/jpeg", "jpeg", "image/jpeg", "gif", "image/gif",
            "pdf", "application/pdf", "txt", "text/plain", "log", "text/plain", "csv", "text/csv",
            "docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final TicketService ticketService;
    private final TicketAttachmentRepository attachments;
    private final UserRepository users;
    private final FileStorageService storage;
    private final TicketHistoryRecorder history;
    private final TicketMapper mapper;

    @Transactional
    public AttachmentResponse upload(UUID ticketId, MultipartFile file, AuthenticatedUser actor) {
        Ticket ticket = ticketService.loadVisible(ticketId, actor);
        if (ticket.getStatus() == TicketStatus.CLOSED) {
            throw new BusinessRuleException("Files cannot be added to a closed ticket");
        }
        if (attachments.countByTicketId(ticketId) >= MAX_PER_TICKET) {
            throw new BusinessRuleException("A ticket can have at most %d attachments".formatted(MAX_PER_TICKET));
        }
        if (file.isEmpty()) {
            throw new InvalidRequestException("The file is empty");
        }
        String name = FileStorageService.safeName(file.getOriginalFilename());
        String contentType = CONTENT_TYPES.get(FileStorageService.extension(name));
        if (contentType == null) {
            throw new InvalidRequestException("This file type is not allowed. Use an image, PDF, text, log, CSV, DOCX or XLSX file.");
        }
        String key = storage.store(file);
        deleteFileIfRolledBack(key);
        TicketAttachment saved = attachments.save(TicketAttachment.builder().ticket(ticket)
                .uploadedBy(users.findById(actor.id()).orElseThrow(() -> ResourceNotFoundException.of("User", actor.id())))
                .originalName(name).storageKey(key).contentType(contentType).sizeBytes(file.getSize()).build());
        history.record(ticket, actor, HistoryAction.ATTACHMENT_ADDED, null, name);
        return mapper.toResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<AttachmentResponse> list(UUID ticketId, AuthenticatedUser user) {
        ticketService.loadVisible(ticketId, user);
        return attachments.findByTicketIdOrderByCreatedAt(ticketId).stream().map(mapper::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public Download download(UUID ticketId, UUID attachmentId, AuthenticatedUser user) {
        ticketService.loadVisible(ticketId, user);
        TicketAttachment a = attachments.findByIdAndTicketId(attachmentId, ticketId)
                .orElseThrow(() -> ResourceNotFoundException.of("Attachment", attachmentId));
        return new Download(a.getOriginalName(), a.getContentType(), storage.load(a.getStorageKey()));
    }

    /** The file system is not transactional, so undo the write by hand if the database says no. */
    private void deleteFileIfRolledBack(String key) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) {
                    storage.delete(key);
                }
            }
        });
    }

    public record Download(String fileName, String contentType, Resource resource) {
    }
}
