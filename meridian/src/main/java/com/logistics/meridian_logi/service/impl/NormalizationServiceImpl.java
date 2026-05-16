package com.logistics.meridian_logi.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.logistics.meridian_logi.dto.*;
import com.logistics.meridian_logi.exception.DocumentParsingException;
import com.logistics.meridian_logi.model.DocumentMetadata;
import com.logistics.meridian_logi.repository.DocumentRepository;
import com.logistics.meridian_logi.service.AiClient;
import com.logistics.meridian_logi.service.NormalizationService;
import com.logistics.meridian_logi.service.SseService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Async;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.reactive.function.client.WebClient;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

@Service
@Slf4j
public class NormalizationServiceImpl implements NormalizationService {

    private final AiClient aiClient;
    private final DocumentRepository documentRepository;
    private final SseService sseService;
    private final ObjectMapper objectMapper;
    private final WebClient groqWebClient;

    public NormalizationServiceImpl(
            AiClient aiClient, 
            DocumentRepository documentRepository, 
            SseService sseService,
            @Value("${groq.api.key}") String groqApiKey) {
        this.aiClient = aiClient;
        this.documentRepository = documentRepository;
        this.sseService = sseService;
        this.objectMapper = new ObjectMapper();
        
        // Resolve the groq key from environment variables (GROQ_API_KEY) if present, else fallback
        String resolvedKey = groqApiKey.startsWith("Bearer ") ? groqApiKey : "Bearer " + groqApiKey;
        
        this.groqWebClient = WebClient.builder()
                .baseUrl("https://api.groq.com/openai/v1/chat/completions")
                .defaultHeader(HttpHeaders.AUTHORIZATION, resolvedKey)
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .build();
    }

    // Mock DB for Master Carriers
    private static final Set<String> MASTER_CARRIERS = Set.of(
            "MAERSK LINE A/S", "MSC", "CMA CGM", "HAPAG-LLOYD", "EVERGREEN", "ONE", "COSCO", "ZIM"
    );

    @Async("virtualThreadExecutor")
    @Override
    public CompletableFuture<NormalizedDocumentResponse> processAsync(MultipartFile file) {
        DocumentMetadata metadata = DocumentMetadata.builder()
                .fileName(file.getOriginalFilename())
                .status("PROCESSING")
                .createdAt(LocalDateTime.now())
                .build();
        documentRepository.save(metadata);
        sseService.sendUpdate(metadata);

        try {
            byte[] fileBytes = file.getBytes();
            String originalFilename = file.getOriginalFilename();

            ByteArrayResource resource = new ByteArrayResource(fileBytes) {
                @Override
                public String getFilename() {
                    return originalFilename;
                }
            };

            // Step 1: Parse PDF via LlamaParse
            log.info("Step 1: Parsing '{}' via LlamaParse cloud API...", originalFilename);
            LlamaParseResult parseResult = aiClient.parsePdf(resource);
            metadata.setRawMarkdown(parseResult.markdown());
            log.info("Step 1 complete. Extracted {} characters of markdown.", parseResult.markdown().length());

            // Step 2: Normalize with Gemini
            log.info("Step 2: Normalizing with Gemini...");
            NormalizedData rawData = aiClient.normalizeWithGemini(parseResult.markdown());
            log.info("Step 2 complete. Document type: {}, Base Confidence: {}", rawData.documentType(), rawData.confidence());

            // Step 3: The Validation Firewall
            log.info("Step 3: Running Validation Firewall...");
            NormalizedDocumentResponse validatedResponse = runValidationFirewall(rawData, parseResult.textItems(), metadata.getId());

            // Save final result
            metadata.setNormalizedJson(validatedResponse.normalizedJson());
            metadata.setConfidence(validatedResponse.confidence());
            metadata.setStatus("COMPLETED");
            documentRepository.save(metadata);
            sseService.sendUpdate(metadata);

            return CompletableFuture.completedFuture(validatedResponse);
        } catch (DocumentParsingException e) {
            metadata.setStatus("FAILED");
            metadata.setErrorMessage(e.getMessage());
            documentRepository.save(metadata);
            sseService.sendUpdate(metadata);
            log.error("Processing failed for '{}': {}", file.getOriginalFilename(), e.getMessage(), e);
            throw e;
        } catch (Exception e) {
            metadata.setStatus("FAILED");
            String errorMsg = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
            metadata.setErrorMessage(errorMsg);
            documentRepository.save(metadata);
            sseService.sendUpdate(metadata);
            log.error("Processing failed for '{}': {}", file.getOriginalFilename(), errorMsg, e);
            throw new DocumentParsingException("Document processing failed: " + errorMsg, e);
        }
    }

    private NormalizedDocumentResponse runValidationFirewall(NormalizedData data, List<LlamaParseTextItem> textItems, Long documentId) {
        Double baseConfidence = data.confidence() != null ? data.confidence() : 0.5;
        String docType = data.documentType() != null ? data.documentType() : "UNKNOWN";
        
        log.info("Validation Firewall: baseConfidence={}, docType={}, textItems={}", baseConfidence, docType, textItems != null ? textItems.size() : 0);

        // === Ground Truth Validation (Carrier Name) ===
        // Soft penalty: drop to 0.6, not 0.1. The carrier may be legitimate but just not in our DB yet.
        ExtractedField<String> carrierField = buildField(data.carrierName(), baseConfidence, textItems);
        if (carrierField.value() != null && !carrierField.value().isBlank()) {
            String upperCarrier = carrierField.value().toUpperCase();
            if (MASTER_CARRIERS.contains(upperCarrier)) {
                log.info("Carrier '{}' verified against master DB.", upperCarrier);
                carrierField = new ExtractedField<>(carrierField.value(), 1.0, carrierField.bbox());
            } else {
                // Soft flag — might be a legitimate domestic carrier not in our ocean-shipping DB
                log.warn("Carrier '{}' not in master DB. Flagging for review (confidence -> 0.6).", upperCarrier);
                carrierField = new ExtractedField<>(carrierField.value(), 0.6, carrierField.bbox());
            }
        }

        // === Format Filter Validation (Container ID ISO 6346) ===
        ExtractedField<String> containerField = buildField(data.containerId(), baseConfidence, textItems);
        if (containerField.value() != null && !containerField.value().isBlank()) {
            if (!isValidISO6346(containerField.value())) {
                log.warn("Container ID '{}' failed ISO 6346 checksum.", containerField.value());
                containerField = new ExtractedField<>(containerField.value(), 0.3, containerField.bbox());
            } else {
                containerField = new ExtractedField<>(containerField.value(), 1.0, containerField.bbox());
            }
        }

        // === Double-Check Filter (LLM validation for BOL) ===
        // Only run the Groq check for BILL_OF_LADING documents. For invoices, the "bolNumber" is just
        // an invoice reference, which will always fail a B/L format check.
        ExtractedField<String> bolField = buildField(data.bolNumber(), baseConfidence, textItems);
        if (bolField.value() != null && !bolField.value().isBlank()) {
            if ("BILL_OF_LADING".equals(docType)) {
                // Only double-check actual B/L documents
                boolean isBolValid = askGroqDoubleCheck(
                        "Is '" + bolField.value() + "' a valid Bill of Lading reference number format? Reply strictly YES or NO.");
                if (!isBolValid) {
                    log.warn("Double-Check rejected BOL '{}'. Flagging for review.", bolField.value());
                    bolField = new ExtractedField<>(bolField.value(), 0.4, bolField.bbox());
                } else {
                    bolField = new ExtractedField<>(bolField.value(), 0.95, bolField.bbox());
                }
            } else {
                // For non-B/L documents, the reference number is fine as-is
                log.info("Skipping B/L format check for {} document. Reference: '{}'", docType, bolField.value());
            }
        }

        // === Build remaining fields (no special validation, inherit base confidence) ===
        ExtractedField<String> typeField = buildField(data.documentType(), baseConfidence, textItems);
        ExtractedField<String> shipperField = buildField(data.shipperName(), baseConfidence, textItems);
        ExtractedField<String> consigneeField = buildField(data.consigneeName(), baseConfidence, textItems);
        ExtractedField<String> polField = buildField(data.portOfLoading(), baseConfidence, textItems);
        ExtractedField<String> podField = buildField(data.portOfDischarge(), baseConfidence, textItems);
        ExtractedField<String> vesselField = buildField(data.vesselName(), baseConfidence, textItems);
        ExtractedField<Double> weightField = buildField(data.totalWeightKg(), baseConfidence, textItems);

        // === Map line items ===
        List<Map<String, Object>> lineItemsList = new ArrayList<>();
        if (data.lineItems() != null) {
            for (NormalizedData.LineItem item : data.lineItems()) {
                Map<String, Object> map = new LinkedHashMap<>();
                map.put("description", buildField(item.description(), baseConfidence, textItems));
                map.put("quantity", buildField(item.quantity(), baseConfidence, textItems));
                map.put("weightKg", buildField(item.weightKg(), baseConfidence, textItems));
                map.put("value", buildField(item.value(), baseConfidence, textItems));
                lineItemsList.add(map);
            }
        }

        // === Calculate overall confidence: WEIGHTED AVERAGE of non-null fields ===
        // Previously used min() which catastrophically tanked the score if any single field was flagged.
        List<ExtractedField<?>> allFields = List.of(
                typeField, carrierField, bolField, shipperField, consigneeField,
                polField, podField, vesselField, containerField, weightField);
        
        double totalConf = 0;
        int count = 0;
        for (ExtractedField<?> f : allFields) {
            if (f.value() != null) {
                totalConf += f.confidence();
                count++;
            }
        }
        double overallConfidence = count > 0 ? totalConf / count : baseConfidence;
        
        log.info("Validation Firewall complete. Overall confidence: {} (from {} non-null fields)", 
                String.format("%.2f", overallConfidence), count);

        return new NormalizedDocumentResponse(
                documentId, typeField, carrierField, bolField, shipperField, consigneeField,
                polField, podField, vesselField, containerField, weightField, lineItemsList, overallConfidence
        );
    }

    private <T> ExtractedField<T> buildField(T value, Double defaultConfidence, List<LlamaParseTextItem> textItems) {
        if (value == null) return new ExtractedField<>(null, defaultConfidence, null);
        String searchStr = value.toString();
        BoundingBox box = findBoundingBox(searchStr, textItems);
        return new ExtractedField<>(value, defaultConfidence, box);
    }

    private BoundingBox findBoundingBox(String query, List<LlamaParseTextItem> textItems) {
        if (query == null || query.isBlank() || textItems == null || textItems.isEmpty()) return null;
        
        String[] words = query.trim().split("\\s+");
        // Find best match in textItems by using the longest word in the query
        String targetWord = "";
        for (String w : words) {
            // Ignore tiny words or symbols
            if (w.length() > targetWord.length() && w.length() > 2) {
                targetWord = w;
            }
        }
        if (targetWord.isBlank()) targetWord = words[0];
        String lowerTarget = targetWord.toLowerCase();
        
        for (LlamaParseTextItem item : textItems) {
            if (item.text() != null && item.bbox() != null) {
                String itemText = item.text().toLowerCase();
                // If the item text contains our target word, or our target word contains the item text
                if (itemText.contains(lowerTarget) || lowerTarget.contains(itemText)) {
                    return new BoundingBox(
                            item.bbox().get("x"),
                            item.bbox().get("y"),
                            item.bbox().get("w"),
                            item.bbox().get("h"),
                            item.page()
                    );
                }
            }
        }
        return null;
    }

    private boolean isValidISO6346(String containerId) {
        if (containerId == null || !containerId.matches("^[A-Z]{4}\\d{7}$")) {
            return false;
        }
        
        // ISO 6346 Checksum Algorithm
        String equipmentId = containerId.substring(0, 10);
        int expectedCheckDigit = Character.getNumericValue(containerId.charAt(10));
        
        int sum = 0;
        for (int i = 0; i < 10; i++) {
            char c = equipmentId.charAt(i);
            int value;
            if (c >= 'A' && c <= 'Z') {
                value = c - 'A' + 10;
                // Adjust for omitted 11, 22, 33
                if (value >= 11) value++;
                if (value >= 22) value++;
                if (value >= 33) value++;
            } else {
                value = c - '0';
            }
            sum += value * Math.pow(2, i);
        }
        
        int calculatedCheckDigit = sum % 11;
        if (calculatedCheckDigit == 10) calculatedCheckDigit = 0;
        
        return calculatedCheckDigit == expectedCheckDigit;
    }

    private boolean askGroqDoubleCheck(String prompt) {
        try {
            Map<String, Object> request = Map.of(
                    "model", "llama3-8b-8192",
                    "messages", List.of(
                            Map.of("role", "system", "content", "You are a logistics data validation bot. Reply STRICTLY with 'YES' or 'NO'."),
                            Map.of("role", "user", "content", prompt)
                    ),
                    "temperature", 0.0
            );

            @SuppressWarnings("unchecked")
            Map<String, Object> response = groqWebClient.post()
                    .bodyValue(request)
                    .retrieve()
                    .bodyToMono(Map.class)
                    .block();

            if (response != null && response.containsKey("choices")) {
                List<?> choices = (List<?>) response.get("choices");
                if (!choices.isEmpty()) {
                    Map<?, ?> choice = (Map<?, ?>) choices.get(0);
                    Map<?, ?> message = (Map<?, ?>) choice.get("message");
                    String content = (String) message.get("content");
                    return content != null && content.toUpperCase().contains("YES");
                }
            }
        } catch (Exception e) {
            log.warn("Groq API Double-Check failed: {}", e.getMessage());
        }
        return false; // Assume invalid if LLM fails
    }

    @Override
    public org.springframework.data.domain.Page<DocumentMetadata> searchHistory(String query, String status, int page, int size) {
        org.springframework.data.domain.Pageable pageable = org.springframework.data.domain.PageRequest.of(
                page, size, org.springframework.data.domain.Sort.by("createdAt").descending());
                
        org.springframework.data.jpa.domain.Specification<DocumentMetadata> spec = com.logistics.meridian_logi.repository.DocumentSpecification.filterDocuments(query, status);
        return documentRepository.findAll(spec, pageable);
    }

    @Override
    public DocumentMetadata updateDocument(Long id, DocumentUpdateRequest updateRequest) {
        DocumentMetadata metadata = documentRepository.findById(id)
                .orElseThrow(() -> new DocumentParsingException("Document not found with id: " + id));

        try {
            Map<String, Object> existingData = new LinkedHashMap<>();
            if (metadata.getNormalizedJson() != null && !metadata.getNormalizedJson().isBlank()) {
                existingData = objectMapper.readValue(metadata.getNormalizedJson(),
                        new TypeReference<LinkedHashMap<String, Object>>() {});
            }

            // The frontend now sends ExtractedField-like objects or values. 
            // We just need to update the `value` and set `confidence` to 1.0 for edited fields.
            for (Map.Entry<String, Object> entry : updateRequest.correctedFields().entrySet()) {
                Object existingField = existingData.get(entry.getKey());
                if (existingField instanceof Map) {
                    Map<String, Object> fieldMap = (Map<String, Object>) existingField;
                    fieldMap.put("value", entry.getValue());
                    fieldMap.put("confidence", 1.0);
                    existingData.put(entry.getKey(), fieldMap);
                } else {
                    // Fallback if not structured
                    existingData.put(entry.getKey(), Map.of("value", entry.getValue(), "confidence", 1.0));
                }
            }

            metadata.setNormalizedJson(objectMapper.writeValueAsString(existingData));
            String newStatus = updateRequest.status() != null ? updateRequest.status() : "VERIFIED";
            metadata.setStatus(newStatus);

            documentRepository.save(metadata);
            sseService.sendUpdate(metadata);
            log.info("Document {} updated and marked as '{}' by human reviewer.", id, newStatus);

            return metadata;
        } catch (Exception e) {
            log.error("Failed to update document {}: {}", id, e.getMessage(), e);
            throw new DocumentParsingException("Failed to update document: " + e.getMessage(), e);
        }
    }
}
