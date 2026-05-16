package com.logistics.meridian_logi.dto;

import java.util.List;

/**
 * Record that Gemini will populate directly from its structured output.
 * Using a strongly-typed LineItem record instead of Map<String, Object>
 * ensures Spring AI sends a strict JSON schema to Gemini, guaranteeing
 * valid, well-structured output every time.
 */
public record NormalizedData(
        String documentType,
        String carrierName,
        String bolNumber,
        String shipperName,
        String consigneeName,
        String portOfLoading,
        String portOfDischarge,
        String vesselName,
        String containerId,
        Double totalWeightKg,
        List<LineItem> lineItems,
        Double confidence
) {
    /**
     * Strongly-typed line item record.
     * By using a concrete record (not Map), Spring AI's BeanOutputConverter
     * generates a JSON schema definition and passes it to Gemini, forcing
     * the model to conform to this exact structure.
     */
    public record LineItem(
            String description,
            Integer quantity,
            Double weightKg,
            String value
    ) {}
}