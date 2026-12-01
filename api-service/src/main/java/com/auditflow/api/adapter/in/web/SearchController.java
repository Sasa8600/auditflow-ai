package com.auditflow.api.adapter.in.web;

import com.auditflow.api.application.HybridSearchService;
import com.auditflow.api.application.port.in.SearchDocumentsUseCase;
import com.auditflow.api.config.UploadProperties;
import com.auditflow.api.domain.search.SearchHit;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Hybrid search over indexed chunks: shows what the RAG step would retrieve, with both ranks. */
@RestController
@RequestMapping("/api/v1/search")
@Tag(name = "Search")
class SearchController {

    private final SearchDocumentsUseCase search;
    private final UploadProperties upload;

    SearchController(SearchDocumentsUseCase search, UploadProperties upload) {
        this.search = search;
        this.upload = upload;
    }

    @Operation(summary = "Hybrid search (pgvector + full-text, Reciprocal Rank Fusion)")
    @PostMapping
    List<Hit> search(@Valid @RequestBody Request request) {
        int topK = request.topK() == null ? 5 : request.topK();
        return search.search(upload.defaultTenant(), request.query(), topK).stream()
                .map(Hit::from)
                .toList();
    }

    record Request(
            @NotBlank @Size(max = 1000) String query,
            @Min(1) @Max(HybridSearchService.MAX_TOP_K) Integer topK) {}

    record Hit(
            String chunkId,
            String documentId,
            int chunkIndex,
            String fileName,
            String content,
            double score,
            Integer vectorRank,
            Integer keywordRank,
            Map<String, Object> metadata) {

        static Hit from(SearchHit h) {
            return new Hit(
                    h.chunkId(),
                    h.documentId(),
                    h.chunkIndex(),
                    h.fileName(),
                    h.content(),
                    h.score(),
                    h.vectorRank(),
                    h.keywordRank(),
                    h.metadata());
        }
    }
}
