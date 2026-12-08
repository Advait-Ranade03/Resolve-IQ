package com.resolveiq.controller;

import com.resolveiq.dto.AiDtos.DuplicateCheckRequest;
import com.resolveiq.dto.AiDtos.DuplicatePairsResponse;
import com.resolveiq.dto.AiDtos.DuplicateResponse;
import com.resolveiq.dto.ApiResponse;
import com.resolveiq.dto.PageResponse;
import com.resolveiq.dto.TicketDtos.AssignRequest;
import com.resolveiq.dto.TicketDtos.AttachmentResponse;
import com.resolveiq.dto.TicketDtos.ClassificationRequest;
import com.resolveiq.dto.TicketDtos.CommentRequest;
import com.resolveiq.dto.TicketDtos.CommentResponse;
import com.resolveiq.dto.TicketDtos.CreateTicketRequest;
import com.resolveiq.dto.TicketDtos.DuplicateRequest;
import com.resolveiq.dto.TicketDtos.HistoryResponse;
import com.resolveiq.dto.TicketDtos.StatusRequest;
import com.resolveiq.dto.TicketDtos.TicketDetail;
import com.resolveiq.dto.TicketDtos.TicketFilter;
import com.resolveiq.dto.TicketDtos.TicketSummary;
import com.resolveiq.dto.TicketDtos.UpdateTicketRequest;
import com.resolveiq.security.AuthenticatedUser;
import com.resolveiq.security.CurrentUser;
import com.resolveiq.service.AttachmentService;
import com.resolveiq.service.DuplicateDetectionService;
import com.resolveiq.service.TicketService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@Tag(name = "Tickets")
@RestController
@RequestMapping("/api/v1/tickets")
@RequiredArgsConstructor
public class TicketController {

    private static final Map<String, String> SORT_FIELDS = Map.of("createdAt", "createdAt", "updatedAt", "updatedAt",
            "priority", "priorityRank", "number", "ticketNumber", "due", "resolutionDueAt", "title", "title");

    private final TicketService ticketService;
    private final AttachmentService attachmentService;
    private final DuplicateDetectionService duplicateService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<TicketDetail> create(@Valid @RequestBody CreateTicketRequest request, @CurrentUser AuthenticatedUser user) {
        return ApiResponse.ok(ticketService.create(request, user));
    }

    @GetMapping
    public ApiResponse<PageResponse<TicketSummary>> search(
            @ParameterObject @Valid @ModelAttribute TicketFilter filter,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(PageRequests.MAX_SIZE) int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort,
            @CurrentUser AuthenticatedUser user) {
        return ApiResponse.ok(ticketService.search(filter, PageRequests.of(page, size, sort, SORT_FIELDS), user));
    }

    @GetMapping("/{id}")
    public ApiResponse<TicketDetail> get(@PathVariable UUID id, @CurrentUser AuthenticatedUser user) {
        return ApiResponse.ok(ticketService.get(id, user));
    }

    @PutMapping("/{id}")
    public ApiResponse<TicketDetail> update(@PathVariable UUID id, @Valid @RequestBody UpdateTicketRequest request,
                                            @CurrentUser AuthenticatedUser user) {
        return ApiResponse.ok(ticketService.update(id, request, user));
    }

    @PutMapping("/{id}/classification")
    @PreAuthorize("hasAnyRole('ADMIN', 'SUPPORT_ENGINEER')")
    public ApiResponse<TicketDetail> classify(@PathVariable UUID id, @Valid @RequestBody ClassificationRequest request,
                                              @CurrentUser AuthenticatedUser user) {
        return ApiResponse.ok(ticketService.classify(id, request, user));
    }

    @PutMapping("/{id}/assignee")
    @PreAuthorize("hasAnyRole('ADMIN', 'SUPPORT_ENGINEER')")
    public ApiResponse<TicketDetail> assign(@PathVariable UUID id, @Valid @RequestBody AssignRequest request,
                                            @CurrentUser AuthenticatedUser user) {
        return ApiResponse.ok(ticketService.assign(id, request.assigneeId(), user));
    }

    @PutMapping("/{id}/status")
    public ApiResponse<TicketDetail> changeStatus(@PathVariable UUID id, @Valid @RequestBody StatusRequest request,
                                                  @CurrentUser AuthenticatedUser user) {
        return ApiResponse.ok(ticketService.changeStatus(id, request, user));
    }

    @GetMapping("/{id}/comments")
    public ApiResponse<List<CommentResponse>> comments(@PathVariable UUID id, @CurrentUser AuthenticatedUser user) {
        return ApiResponse.ok(ticketService.comments(id, user));
    }

    @PostMapping("/{id}/comments")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<CommentResponse> addComment(@PathVariable UUID id, @Valid @RequestBody CommentRequest request,
                                                   @CurrentUser AuthenticatedUser user) {
        return ApiResponse.ok(ticketService.addComment(id, request, user));
    }

    @GetMapping("/{id}/history")
    public ApiResponse<List<HistoryResponse>> history(@PathVariable UUID id, @CurrentUser AuthenticatedUser user) {
        return ApiResponse.ok(ticketService.history(id, user));
    }

    @GetMapping("/{id}/attachments")
    public ApiResponse<List<AttachmentResponse>> attachments(@PathVariable UUID id, @CurrentUser AuthenticatedUser user) {
        return ApiResponse.ok(attachmentService.list(id, user));
    }

    @PostMapping(path = "/{id}/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<AttachmentResponse> upload(@PathVariable UUID id, @RequestPart("file") MultipartFile file,
                                                  @CurrentUser AuthenticatedUser user) {
        return ApiResponse.ok(attachmentService.upload(id, file, user));
    }

    @GetMapping("/{id}/attachments/{attachmentId}")
    public ResponseEntity<Resource> download(@PathVariable UUID id, @PathVariable UUID attachmentId,
                                             @CurrentUser AuthenticatedUser user) {
        AttachmentService.Download file = attachmentService.download(id, attachmentId, user);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(file.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(file.fileName(), StandardCharsets.UTF_8).build().toString())
                .body(file.resource());
    }

    @PostMapping("/duplicates/check")
    public ApiResponse<DuplicateResponse> checkDuplicates(@Valid @RequestBody DuplicateCheckRequest request,
                                                          @CurrentUser AuthenticatedUser user) {
        return ApiResponse.ok(duplicateService.check(request, user));
    }

    @GetMapping("/duplicates/pairs")
    @PreAuthorize("hasAnyRole('ADMIN', 'SUPPORT_ENGINEER')")
    public ApiResponse<DuplicatePairsResponse> duplicatePairs(@CurrentUser AuthenticatedUser user) {
        return ApiResponse.ok(duplicateService.openPairs(user));
    }

    @GetMapping("/{id}/duplicates")
    public ApiResponse<DuplicateResponse> duplicates(@PathVariable UUID id, @CurrentUser AuthenticatedUser user) {
        return ApiResponse.ok(duplicateService.findFor(id, user));
    }

    @PutMapping("/{id}/duplicate-of")
    @PreAuthorize("hasAnyRole('ADMIN', 'SUPPORT_ENGINEER')")
    public ApiResponse<TicketDetail> markDuplicate(@PathVariable UUID id, @RequestBody DuplicateRequest request,
                                                   @CurrentUser AuthenticatedUser user) {
        return ApiResponse.ok(ticketService.markDuplicate(id, request.duplicateOfId(), user));
    }
}
