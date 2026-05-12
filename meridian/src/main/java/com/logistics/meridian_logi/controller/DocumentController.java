package com.logistics.meridian_logi.controller;

import com.logistics.meridian_logi.dto.NormalizedDocumentResponse;
import com.logistics.meridian_logi.model.DocumentMetadata;
import com.logistics.meridian_logi.service.NormalizationService;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.concurrent.CompletableFuture;

@RestController
@RequestMapping("/api/v1/documents")
@RequiredArgsConstructor
@CrossOrigin(origins = "http://localhost:5173")
@Slf4j
public class DocumentController {

    private final NormalizationService normalizationService;

    @PostMapping("/process")
    public CompletableFuture<ResponseEntity<NormalizedDocumentResponse>> processDocument(
            @RequestParam("file") @NotNull MultipartFile file) {
        log.info("Received document: {}", file.getOriginalFilename());
        return normalizationService.processAsync(file)
                .thenApply(ResponseEntity::ok);
    }

    @GetMapping("/history")
    public ResponseEntity<Iterable<DocumentMetadata>> getHistory() {
        // For demo, return all; in production, use pagination
        return ResponseEntity.ok(normalizationService.getAllHistory());
    }
}