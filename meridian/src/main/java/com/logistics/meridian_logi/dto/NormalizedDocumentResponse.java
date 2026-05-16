package com.logistics.meridian_logi.dto;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;

public record NormalizedDocumentResponse(
        Long documentId,
        ExtractedField<String> documentType,
        ExtractedField<String> carrierName,
        ExtractedField<String> bolNumber,
        ExtractedField<String> shipperName,
        ExtractedField<String> consigneeName,
        ExtractedField<String> portOfLoading,
        ExtractedField<String> portOfDischarge,
        ExtractedField<String> vesselName,
        ExtractedField<String> containerId,
        ExtractedField<Double> totalWeightKg,
        List<Map<String, Object>> lineItems,
        Double confidence
) {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    public String normalizedJson() {
        try {
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("documentType", documentType);
            data.put("carrierName", carrierName);
            data.put("bolNumber", bolNumber);
            data.put("shipperName", shipperName);
            data.put("consigneeName", consigneeName);
            data.put("portOfLoading", portOfLoading);
            data.put("portOfDischarge", portOfDischarge);
            data.put("vesselName", vesselName);
            data.put("containerId", containerId);
            data.put("totalWeightKg", totalWeightKg);
            data.put("lineItems", lineItems != null ? lineItems : List.of());
            data.put("confidence", confidence);
            return MAPPER.writeValueAsString(data);
        } catch (Exception e) {
            return "{\"error\":\"JSON serialization failed\"}";
        }
    }

    public NormalizedDocumentResponse withDocumentId(Long id) {
        return new NormalizedDocumentResponse(
                id, documentType, carrierName, bolNumber, shipperName, consigneeName,
                portOfLoading, portOfDischarge, vesselName, containerId,
                totalWeightKg, lineItems, confidence);
    }
}