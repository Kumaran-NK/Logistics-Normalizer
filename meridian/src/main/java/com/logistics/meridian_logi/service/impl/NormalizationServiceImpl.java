package com.logistics.meridian_logi.service.impl;


import com.logistics.meridian_logi.dto.NormalizedDocumentResponse;
import com.logistics.meridian_logi.exception.DocumentParsingException;
import com.logistics.meridian_logi.model.DocumentMetadata;
import com.logistics.meridian_logi.repository.DocumentRepository;
import com.logistics.meridian_logi.service.AiClient;
import com.logistics.meridian_logi.service.NormalizationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CompletableFuture;

@Service
@RequiredArgsConstructor
@Slf4j
public class NormalizationServiceImpl implements NormalizationService {

    private final AiClient aiClient;
    private final DocumentRepository documentRepository;

    @Async("virtualThreadExecutor")
    @Override
    public CompletableFuture<NormalizedDocumentResponse> processAsync(MultipartFile file) {
        DocumentMetadata metadata = DocumentMetadata.builder()
                .fileName(file.getOriginalFilename())
                .status("PROCESSING")
                .createdAt(LocalDateTime.now())
                .build();
        documentRepository.save(metadata);

        try {
            // Read file bytes eagerly to avoid issues with async multipart cleanup
            byte[] fileBytes = file.getBytes();
            String originalFilename = file.getOriginalFilename();

            ByteArrayResource resource = new ByteArrayResource(fileBytes) {
                @Override
                public String getFilename() {
                    return originalFilename;
                }
            };

            // Step 1: Parse PDF via LlamaParse cloud API
            log.info("Step 1: Parsing '{}' via LlamaParse cloud API...", originalFilename);
            String rawMarkdown = aiClient.parsePdfToText(resource);
            metadata.setRawMarkdown(rawMarkdown);
            log.info("Step 1 complete. Extracted {} characters of markdown.", rawMarkdown.length());

            // Step 2: Normalize with Gemini
            log.info("Step 2: Normalizing with Gemini...");
            NormalizedDocumentResponse response = aiClient.normalizeWithGemini(rawMarkdown);
            log.info("Step 2 complete. Document type: {}, Confidence: {}",
                    response.documentType(), response.confidence());

            // Save final result
            metadata.setNormalizedJson(response.normalizedJson());
            metadata.setConfidence(response.confidence());
            metadata.setStatus("COMPLETED");
            documentRepository.save(metadata);

            return CompletableFuture.completedFuture(response);
        } catch (DocumentParsingException e) {
            metadata.setStatus("FAILED");
            metadata.setErrorMessage(e.getMessage());
            documentRepository.save(metadata);
            log.error("Processing failed for '{}': {}", file.getOriginalFilename(), e.getMessage(), e);
            throw e;
        } catch (Exception e) {
            metadata.setStatus("FAILED");
            String errorMsg = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            metadata.setErrorMessage(errorMsg);
            documentRepository.save(metadata);
            log.error("Processing failed for '{}': {}", file.getOriginalFilename(), errorMsg, e);
            throw new DocumentParsingException("Document processing failed: " + errorMsg, e);
        }
    }

    @Override
    public List<DocumentMetadata> getAllHistory() {
        return documentRepository.findAll();
    }
}
