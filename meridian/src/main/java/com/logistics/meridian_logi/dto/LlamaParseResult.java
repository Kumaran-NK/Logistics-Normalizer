package com.logistics.meridian_logi.dto;

import java.util.List;

public record LlamaParseResult(
    String markdown,
    List<LlamaParseTextItem> textItems
) {}
