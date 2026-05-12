package com.logistics.meridian_logi.dto;


import java.util.List;
import java.util.Map;

/**
 * Response returned to the client after successful normalization.
 */
public record NormalizedDocumentResponse(
        String documentType,
        String carrierName,
        String bolNumber,
        Double totalWeightKg,
        List<Map<String, Object>> lineItems,
        Double confidence
) {
    public NormalizedDocumentResponse(NormalizedData data) {
        this(data.documentType(), data.carrierName(), data.bolNumber(),
             data.totalWeightKg(),
             data.lineItems() != null ? data.lineItems() : List.of(),
             data.confidence() != null ? data.confidence() : 0.5);
    }

    // Method to return normalized JSON string for storage
    public String normalizedJson() {
        StringBuilder sb = new StringBuilder("{");
        sb.append("\"documentType\":").append(jsonValue(documentType)).append(",");
        sb.append("\"carrierName\":").append(jsonValue(carrierName)).append(",");
        sb.append("\"bolNumber\":").append(jsonValue(bolNumber)).append(",");
        sb.append("\"totalWeightKg\":").append(totalWeightKg != null ? totalWeightKg : "null").append(",");
        sb.append("\"lineItems\":").append(lineItems != null ? lineItems : "[]").append(",");
        sb.append("\"confidence\":").append(confidence != null ? confidence : "null");
        sb.append("}");
        return sb.toString();
    }

    private static String jsonValue(String val) {
        if (val == null) return "null";
        return "\"" + val.replace("\"", "\\\"") + "\"";
    }
}