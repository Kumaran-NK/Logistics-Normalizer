package com.logistics.meridian_logi.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.io.File;

@RestController
@RequestMapping("/api/v1/config")
@CrossOrigin(origins = "http://localhost:5173")
public class ConfigController {

    // Simple in-memory configuration store for local usage
    private final Map<String, String> settings = new ConcurrentHashMap<>();

    public ConfigController() {
        // Default value
        settings.put("excelPath", new File(System.getProperty("user.dir"), "sync_folder/logistics_tracker.xlsx").getAbsolutePath());
    }

    @GetMapping("/excel-path")
    public ResponseEntity<Map<String, String>> getExcelPath() {
        return ResponseEntity.ok(Map.of("path", settings.get("excelPath")));
    }

    @PostMapping("/excel-path")
    public ResponseEntity<Map<String, String>> setExcelPath(@RequestBody Map<String, String> request) {
        if (request.containsKey("path")) {
            settings.put("excelPath", request.get("path"));
        }
        return ResponseEntity.ok(Map.of("path", settings.get("excelPath")));
    }
}
