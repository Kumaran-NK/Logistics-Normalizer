package com.logistics.meridian_logi.dto;

import jakarta.validation.constraints.NotNull;
import java.util.Map;

/**
 * Request body for human-in-the-loop corrections.
 * The frontend sends the corrected fields as a JSON map.
 */
public record DocumentUpdateRequest(
        @NotNull Map<String, Object> correctedFields,
        String status  // optional: e.g., "VERIFIED"
) {}
