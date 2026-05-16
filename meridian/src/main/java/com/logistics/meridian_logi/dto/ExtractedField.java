package com.logistics.meridian_logi.dto;

public record ExtractedField<T>(
    T value,
    Double confidence,
    BoundingBox bbox
) {}
