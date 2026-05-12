package com.logistics.meridian_logi.dto;


import java.util.List;
import java.util.Map;

/**
 * Record that Gemini will populate directly from its structured output.
 */
public record NormalizedData(
        String documentType,
        String carrierName,
        String bolNumber,
        Double totalWeightKg,
        List<Map<String, Object>> lineItems,
        Double confidence
)
{
    
}