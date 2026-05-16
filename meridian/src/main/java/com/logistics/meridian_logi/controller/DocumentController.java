package com.logistics.meridian_logi.controller;

import com.logistics.meridian_logi.dto.DocumentUpdateRequest;
import com.logistics.meridian_logi.dto.NormalizedDocumentResponse;
import com.logistics.meridian_logi.model.DocumentMetadata;
import com.logistics.meridian_logi.service.NormalizationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.concurrent.CompletableFuture;

import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import com.logistics.meridian_logi.service.SseService;

@RestController
@RequestMapping("/api/v1/documents")
@RequiredArgsConstructor
@CrossOrigin(origins = "http://localhost:5173")
@Slf4j
public class DocumentController {

    private final NormalizationService normalizationService;
    private final SseService sseService;

    @GetMapping("/stream")
    public SseEmitter streamUpdates() {
        return sseService.createEmitter();
    }

    @PostMapping("/process")
    public CompletableFuture<ResponseEntity<NormalizedDocumentResponse>> processDocument(
            @RequestParam("file") @NotNull MultipartFile file) {
        log.info("Received document: {}", file.getOriginalFilename());
        return normalizationService.processAsync(file)
                .thenApply(ResponseEntity::ok);
    }

    @GetMapping("/history")
    public ResponseEntity<org.springframework.data.domain.Page<DocumentMetadata>> getHistory(
            @RequestParam(required = false) String query,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(normalizationService.searchHistory(query, status, page, size));
    }

    /**
     * Human-in-the-loop: Save user corrections to a previously processed document.
     * Changes the document status from COMPLETED to VERIFIED.
     */
    @PutMapping("/{id}")
    public ResponseEntity<DocumentMetadata> updateDocument(
            @PathVariable Long id,
            @RequestBody @Valid DocumentUpdateRequest updateRequest) {
        log.info("Received human corrections for document ID: {}", id);
        DocumentMetadata updated = normalizationService.updateDocument(id, updateRequest);
        return ResponseEntity.ok(updated);
    }
}