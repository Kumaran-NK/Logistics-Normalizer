package com.logistics.meridian_logi.service;

import com.logistics.meridian_logi.model.DocumentMetadata;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

public interface SseService {
    SseEmitter createEmitter();
    void sendUpdate(DocumentMetadata metadata);
}
