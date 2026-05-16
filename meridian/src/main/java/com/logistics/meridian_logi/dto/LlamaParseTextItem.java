package com.logistics.meridian_logi.dto;

import java.util.Map;

public record LlamaParseTextItem(
    String text,
    int page,
    Map<String, Double> bbox // Typically contains x, y, w, h
) {}
