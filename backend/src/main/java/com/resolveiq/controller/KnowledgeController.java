package com.resolveiq.controller;

import com.resolveiq.dto.ApiResponse;
import com.resolveiq.dto.KnowledgeDtos.AnswerResponse;
import com.resolveiq.dto.KnowledgeDtos.AskRequest;
import com.resolveiq.dto.KnowledgeDtos.DocumentDetail;
import com.resolveiq.dto.KnowledgeDtos.DocumentResponse;
import com.resolveiq.dto.KnowledgeDtos.SearchResponse;
import com.resolveiq.dto.PageResponse;
import com.resolveiq.enums.DocumentAudience;
import com.resolveiq.enums.TicketCategory;
import com.resolveiq.rag.KnowledgeAssistantService;
import com.resolveiq.rag.KnowledgeDocumentService;
import com.resolveiq.rag.KnowledgeSearchService;
import com.resolveiq.security.AuthenticatedUser;
import com.resolveiq.security.CurrentUser;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@Tag(name = "Knowledge base")
@RestController
@RequestMapping("/api/v1/knowledge")
@RequiredArgsConstructor
public class KnowledgeController {

    private final KnowledgeDocumentService documentService;
    private final KnowledgeSearchService searchService;
    private final KnowledgeAssistantService assistantService;

    @GetMapping("/documents")
    public ApiResponse<List<DocumentResponse>> list(@CurrentUser AuthenticatedUser user) {
        return ApiResponse.ok(documentService.list(user));
    }

    @GetMapping("/documents/{id}")
    public ApiResponse<DocumentDetail> get(@PathVariable UUID id, @CurrentUser AuthenticatedUser user) {
        return ApiResponse.ok(documentService.get(id, user));
    }

    @PostMapping(path = "/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ApiResponse<DocumentResponse> upload(@RequestPart("file") MultipartFile file,
                                                @RequestParam(required = false) String title,
                                                @RequestParam TicketCategory category,
                                                @RequestParam(defaultValue = "EVERYONE") DocumentAudience audience,
                                                @CurrentUser AuthenticatedUser user) {
        return ApiResponse.ok(documentService.upload(file, title, category, audience, user));
    }

    @PostMapping("/documents/{id}/reindex")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ApiResponse<DocumentResponse> reindex(@PathVariable UUID id, @CurrentUser AuthenticatedUser user) {
        return ApiResponse.ok(documentService.reindex(id, user));
    }

    @DeleteMapping("/documents/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Void> delete(@PathVariable UUID id, @CurrentUser AuthenticatedUser user) {
        documentService.delete(id, user);
        return ApiResponse.ok(null);
    }

    /** Retrieval only, without asking the model. */
    @GetMapping("/search")
    public ApiResponse<SearchResponse> search(@RequestParam @NotBlank @Size(max = 2000) String q,
                                              @RequestParam(required = false) TicketCategory category,
                                              @CurrentUser AuthenticatedUser user) {
        var result = searchService.search(q, category, user);
        return ApiResponse.ok(new SearchResponse(result.mode(), result.allReferences()));
    }

    @PostMapping("/ask")
    public ApiResponse<AnswerResponse> ask(@Valid @RequestBody AskRequest request, @CurrentUser AuthenticatedUser user) {
        return ApiResponse.ok(assistantService.ask(request, user));
    }

    @GetMapping("/history")
    public ApiResponse<PageResponse<AnswerResponse>> history(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(PageRequests.MAX_SIZE) int size,
            @CurrentUser AuthenticatedUser user) {
        return ApiResponse.ok(assistantService.history(page, size, user));
    }
}
