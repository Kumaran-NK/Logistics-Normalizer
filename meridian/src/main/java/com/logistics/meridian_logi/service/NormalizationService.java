package com.logistics.meridian_logi.service;

import com.logistics.meridian_logi.dto.NormalizedDocumentResponse;
import com.logistics.meridian_logi.model.DocumentMetadata;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.concurrent.CompletableFuture;

public interface NormalizationService {
    CompletableFuture<NormalizedDocumentResponse> processAsync(MultipartFile file);
    List<DocumentMetadata> getAllHistory();
}