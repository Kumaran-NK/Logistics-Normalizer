package com.logistics.meridian_logi.service;

import com.logistics.meridian_logi.dto.DocumentUpdateRequest;
import com.logistics.meridian_logi.dto.NormalizedDocumentResponse;
import com.logistics.meridian_logi.model.DocumentMetadata;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.concurrent.CompletableFuture;

import org.springframework.data.domain.Page;

public interface NormalizationService {
    CompletableFuture<NormalizedDocumentResponse> processAsync(MultipartFile file);
    Page<DocumentMetadata> searchHistory(String query, String status, int page, int size);
    DocumentMetadata updateDocument(Long id, DocumentUpdateRequest updateRequest);
}