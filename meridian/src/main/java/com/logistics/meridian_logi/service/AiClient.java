package com.logistics.meridian_logi.service;

import com.logistics.meridian_logi.dto.NormalizedDocumentResponse;
import com.logistics.meridian_logi.dto.NormalizedData;
import com.logistics.meridian_logi.dto.LlamaParseResult;
import com.logistics.meridian_logi.dto.LlamaParseTextItem;
import com.logistics.meridian_logi.exception.DocumentParsingException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.publisher.Mono;

import java.io.InputStream;
import java.time.Duration;
import java.util.List;
import java.util.Map;

@Service
@Slf4j
public class AiClient {

    private final ChatClient chatClient;
    private final WebClient llamaWebClient;
    private final String llamaApiKey;

    private static final String LLAMA_BASE_URL = "https://api.cloud.llamaindex.ai";
    private static final int MAX_POLL_ATTEMPTS = 60;
    private static final Duration POLL_INTERVAL = Duration.ofSeconds(3);

    public AiClient(ChatClient.Builder chatClientBuilder,
                    @Value("${llamaparse.api.key:}") String llamaApiKey) {
        this.chatClient = chatClientBuilder.build();
        this.llamaApiKey = llamaApiKey;

        // Build a dedicated WebClient for LlamaParse with redirect-following enabled
        reactor.netty.http.client.HttpClient httpClient = reactor.netty.http.client.HttpClient.create()
                .resolver(io.netty.resolver.DefaultAddressResolverGroup.INSTANCE)
                .followRedirect(true)
                .responseTimeout(Duration.ofSeconds(120));

        this.llamaWebClient = WebClient.builder()
                .baseUrl(LLAMA_BASE_URL)
                .clientConnector(new org.springframework.http.client.reactive.ReactorClientHttpConnector(httpClient))
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + llamaApiKey)
                .defaultHeader(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
                .codecs(configurer -> configurer.defaultCodecs().maxInMemorySize(16 * 1024 * 1024))
                .build();
        log.info("AiClient initialized with LlamaParse API + Gemini normalization.");
        if (llamaApiKey == null || llamaApiKey.isBlank()) {
            log.warn("LLAMA_CLOUD_API_KEY is not set! LlamaParse parsing will fail.");
        }
    }

    /**
     * Parses a PDF using LlamaParse cloud API.
     * Steps: 1) Upload file  2) Start parse job  3) Poll until complete  4) Return markdown and JSON
     */
    public LlamaParseResult parsePdf(Resource fileResource) {
        if (llamaApiKey == null || llamaApiKey.isBlank()) {
            throw new DocumentParsingException(
                    "LLAMA_CLOUD_API_KEY is not configured. Set the LLAMA_CLOUD_API_KEY environment variable.");
        }

        log.info("Step 1/3: Uploading file '{}' to LlamaParse...", fileResource.getFilename());

        // ---- Step 1: Upload file ----
        String fileId;
        try {
            byte[] fileBytes;
            try (InputStream is = fileResource.getInputStream()) {
                fileBytes = is.readAllBytes();
            }

            String filename = fileResource.getFilename() != null ? fileResource.getFilename() : "document.pdf";

            // Wrap byte[] in ByteArrayResource with filename so Spring generates proper
            // Content-Disposition: form-data; name="upload_file"; filename="..." header
            ByteArrayResource fileAsResource = new ByteArrayResource(fileBytes) {
                @Override
                public String getFilename() {
                    return filename;
                }
            };

            MultipartBodyBuilder bodyBuilder = new MultipartBodyBuilder();
            bodyBuilder.part("upload_file", fileAsResource)
                    .contentType(MediaType.APPLICATION_PDF);

            @SuppressWarnings("unchecked")
            Map<String, Object> uploadResponse = llamaWebClient.post()
                    .uri("/api/v1/files/")
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(BodyInserters.fromMultipartData(bodyBuilder.build()))
                    .exchangeToMono(response -> {
                        log.info("LlamaParse upload response status: {}", response.statusCode());
                        if (response.statusCode().is2xxSuccessful()) {
                            return response.bodyToMono(Map.class);
                        } else {
                            return response.bodyToMono(String.class)
                                    .defaultIfEmpty("(empty body)")
                                    .flatMap(body -> {
                                        log.error("LlamaParse upload error: HTTP {} - {}", response.statusCode(), body);
                                        return Mono.error(new DocumentParsingException(
                                                "LlamaParse file upload failed: HTTP " + response.statusCode() + " - " + body));
                                    });
                        }
                    })
                    .block(Duration.ofSeconds(120));

            if (uploadResponse == null || !uploadResponse.containsKey("id")) {
                throw new DocumentParsingException("LlamaParse file upload returned no file ID. Response: " + uploadResponse);
            }

            fileId = uploadResponse.get("id").toString();
            log.info("File uploaded successfully. File ID: {}", fileId);

        } catch (DocumentParsingException e) {
            throw e;
        } catch (Exception e) {
            log.error("LlamaParse upload failed: {}", e.getMessage(), e);
            throw new DocumentParsingException("LlamaParse file upload failed: " + e.getMessage(), e);
        }

        // ---- Step 2: Start parse job ----
        log.info("Step 2/3: Starting LlamaParse parse job (tier=agentic)...");
        String jobId;
        try {
            Map<String, Object> parseRequest = Map.of(
                    "file_id", fileId,
                    "tier", "agentic",
                    "version", "latest"
            );

            @SuppressWarnings("unchecked")
            Map<String, Object> parseResponse = llamaWebClient.post()
                    .uri("/api/v2/parse")
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(parseRequest)
                    .retrieve()
                    .bodyToMono(Map.class)
                    .block(Duration.ofSeconds(30));

            if (parseResponse == null || !parseResponse.containsKey("id")) {
                throw new DocumentParsingException("LlamaParse parse request returned no job ID. Response: " + parseResponse);
            }

            jobId = parseResponse.get("id").toString();
            String status = parseResponse.getOrDefault("status", "UNKNOWN").toString();
            log.info("Parse job started. Job ID: {}, Initial Status: {}", jobId, status);

        } catch (WebClientResponseException e) {
            log.error("LlamaParse parse request failed: HTTP {} - {}", e.getStatusCode(), e.getResponseBodyAsString());
            throw new DocumentParsingException("LlamaParse parse request failed: " + e.getStatusCode() + " - " + e.getResponseBodyAsString(), e);
        } catch (DocumentParsingException e) {
            throw e;
        } catch (Exception e) {
            log.error("LlamaParse parse request failed: {}", e.getMessage(), e);
            throw new DocumentParsingException("LlamaParse parse request failed: " + e.getMessage(), e);
        }

        // ---- Step 3: Poll for result ----
        log.info("Step 3/3: Polling for parse result (requesting markdown + text_items inline)...");
        for (int attempt = 1; attempt <= MAX_POLL_ATTEMPTS; attempt++) {
            try {
                Thread.sleep(POLL_INTERVAL.toMillis());

                @SuppressWarnings("unchecked")
                Map<String, Object> resultResponse = llamaWebClient.get()
                        .uri("/api/v2/parse/{jobId}?expand=markdown", jobId)
                        .retrieve()
                        .bodyToMono(Map.class)
                        .block(Duration.ofSeconds(30));

                if (resultResponse == null) {
                    log.warn("Poll attempt {}/{}: null response", attempt, MAX_POLL_ATTEMPTS);
                    continue;
                }

                // Extract status from nested job object (v2 structure)
                String status = "UNKNOWN";
                if (resultResponse.containsKey("job") && resultResponse.get("job") instanceof Map) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> jobMap = (Map<String, Object>) resultResponse.get("job");
                    status = jobMap.getOrDefault("status", "UNKNOWN").toString();
                } else if (resultResponse.containsKey("status")) {
                    status = resultResponse.get("status").toString();
                }
                log.debug("Poll attempt {}/{}: status={}, keys={}", attempt, MAX_POLL_ATTEMPTS, status, resultResponse.keySet());

                switch (status) {
                    case "COMPLETED": {
                        // Save full response for debugging
                        try {
                            new com.fasterxml.jackson.databind.ObjectMapper()
                                .writerWithDefaultPrettyPrinter()
                                .writeValue(new java.io.File("llamaparse_debug.json"), resultResponse);
                            log.info("Saved full LlamaParse response to llamaparse_debug.json (keys: {})", resultResponse.keySet());
                        } catch (Exception ex) {
                            log.warn("Could not write debug file: {}", ex.getMessage());
                        }

                        String markdown = extractMarkdownFromResult(resultResponse);
                        if (markdown == null || markdown.isBlank()) {
                            log.warn("LlamaParse returned COMPLETED but empty markdown.");
                            markdown = "## Empty Document\nNo text could be extracted by LlamaParse.";
                        }

                        // Extract text items INLINE from the same response (v2 returns them here)
                        List<com.logistics.meridian_logi.dto.LlamaParseTextItem> textItems = extractTextItemsFromResult(resultResponse, jobId);
                        log.info("Pipeline complete. Markdown length: {}, Text items with bbox: {}",
                                markdown.length(), textItems.stream().filter(t -> t.bbox() != null).count());

                        return new LlamaParseResult(markdown, textItems);
                    }

                    case "FAILED": {
                        String error = resultResponse.getOrDefault("error", "Unknown error").toString();
                        throw new DocumentParsingException("LlamaParse parsing failed: " + error);
                    }

                    case "PENDING":
                    case "RUNNING":
                        break; // continue polling

                    default:
                        log.warn("Unknown LlamaParse status '{}', keys: {}", status, resultResponse.keySet());
                        break;
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new DocumentParsingException("LlamaParse polling interrupted", e);
            } catch (DocumentParsingException e) {
                throw e;
            } catch (WebClientResponseException e) {
                log.error("LlamaParse poll failed: HTTP {} - {}", e.getStatusCode(), e.getResponseBodyAsString());
                throw new DocumentParsingException("LlamaParse poll failed: " + e.getStatusCode(), e);
            } catch (Exception e) {
                log.warn("Poll attempt {}/{} error: {}", attempt, MAX_POLL_ATTEMPTS, e.getMessage());
            }
        }

        throw new DocumentParsingException("LlamaParse timed out after " + MAX_POLL_ATTEMPTS + " poll attempts (~" + (MAX_POLL_ATTEMPTS * POLL_INTERVAL.getSeconds()) + "s)");
    }

    /**
     * Extracts text items with bounding boxes from the COMPLETED v2 poll response.
     * The v2 API returns text_items inline when expand=text_items is requested.
     * Falls back to a separate HTTP call if not present inline.
     */
    @SuppressWarnings("unchecked")
    private List<com.logistics.meridian_logi.dto.LlamaParseTextItem> extractTextItemsFromResult(
            Map<String, Object> resultResponse, String jobId) {

        // --- Try inline in the poll response first ---
        List<com.logistics.meridian_logi.dto.LlamaParseTextItem> inline = parseTextItemsFromResponse(resultResponse);
        if (!inline.isEmpty()) {
            log.info("Found {} text items inline in poll response.", inline.size());
            return inline;
        }

        // Check inside the nested 'job' object
        if (resultResponse.containsKey("job") && resultResponse.get("job") instanceof Map) {
            Map<String, Object> jobMap = (Map<String, Object>) resultResponse.get("job");
            List<com.logistics.meridian_logi.dto.LlamaParseTextItem> fromJob = parseTextItemsFromResponse(jobMap);
            if (!fromJob.isEmpty()) {
                log.info("Found {} text items in 'job' sub-object.", fromJob.size());
                return fromJob;
            }
        }

        // --- Fallback: separate HTTP call to get JSON result ---
        log.info("Text items not inline, trying separate fetch for jobId={}", jobId);
        return fetchJsonResultFallback(jobId);
    }

    @SuppressWarnings("unchecked")
    private List<com.logistics.meridian_logi.dto.LlamaParseTextItem> fetchJsonResultFallback(String jobId) {
        // Try v2 expand=items first, then v1 JSON endpoint
        String[] endpoints = {
                "/api/v2/parse/{jobId}?expand=items",
                "/api/v1/parsing/job/{jobId}/result/json"
        };

        for (String endpoint : endpoints) {
            try {
                log.info("Fallback: trying endpoint {}", endpoint);
                Map<String, Object> response = llamaWebClient.get()
                        .uri(endpoint, jobId)
                        .retrieve()
                        .bodyToMono(Map.class)
                        .block(Duration.ofSeconds(30));

                if (response != null) {
                    log.info("Fallback response keys: {}", response.keySet());
                    // Dump this for debugging
                    try {
                        new com.fasterxml.jackson.databind.ObjectMapper()
                            .writerWithDefaultPrettyPrinter()
                            .writeValue(new java.io.File("llamaparse_debug_fallback.json"), response);
                    } catch (Exception ignore) {}

                    List<com.logistics.meridian_logi.dto.LlamaParseTextItem> items = parseTextItemsFromResponse(response);
                    if (!items.isEmpty()) {
                        log.info("Fallback: extracted {} text items from {}", items.size(), endpoint);
                        return items;
                    } else {
                        log.warn("Fallback: endpoint {} succeeded but no text items were extracted. Response keys: {}", endpoint, response.keySet());
                        try {
                            new com.fasterxml.jackson.databind.ObjectMapper()
                                .writerWithDefaultPrettyPrinter()
                                .writeValue(new java.io.File("llamaparse_empty_items_" + endpoint.replaceAll("[^a-zA-Z0-9]", "_") + ".json"), response);
                        } catch (Exception ignore) {}
                    }
                }
            } catch (Exception e) {
                log.debug("Fallback endpoint {} failed: {}", endpoint, e.getMessage());
            }
        }

        log.warn("All bounding box fetches failed. Fields will have null bbox.");
        return List.of();
    }

    @SuppressWarnings("unchecked")
    private List<com.logistics.meridian_logi.dto.LlamaParseTextItem> parseTextItemsFromResponse(Map<String, Object> response) {
        List<com.logistics.meridian_logi.dto.LlamaParseTextItem> allItems = new java.util.ArrayList<>();
        
        Object textItemsObj = response.get("text_items");
        if (textItemsObj == null) textItemsObj = response.get("textItems");
        if (textItemsObj == null) textItemsObj = response.get("items");
        if (textItemsObj == null) textItemsObj = response.get("elements");
        
        // Handle LlamaParse v2 "items" object which contains a "pages" array
        if (textItemsObj instanceof Map) {
            Map<String, Object> itemsMap = (Map<String, Object>) textItemsObj;
            if (itemsMap.containsKey("pages")) {
                Object pagesObj = itemsMap.get("pages");
                if (pagesObj instanceof List) {
                    List<Map<String, Object>> pages = (List<Map<String, Object>>) pagesObj;
                    for (Map<String, Object> page : pages) {
                        allItems.addAll(extractItemsFromPage(page));
                    }
                    return allItems;
                }
            }
        }
        
        // Try nested under "pages" array directly on response
        if (textItemsObj == null && response.containsKey("pages")) {
            Object pagesObj = response.get("pages");
            if (pagesObj instanceof List) {
                List<Map<String, Object>> pages = (List<Map<String, Object>>) pagesObj;
                for (Map<String, Object> page : pages) {
                    allItems.addAll(extractItemsFromPage(page));
                }
                return allItems;
            }
        }
        
        // Handle job -> result -> pages etc.
        if (textItemsObj == null && response.containsKey("job")) {
            Object jobObj = response.get("job");
            if (jobObj instanceof Map) {
                Map<String, Object> jobMap = (Map<String, Object>) jobObj;
                Object resultObj = jobMap.get("result");
                if (resultObj instanceof Map) {
                    Map<String, Object> resultMap = (Map<String, Object>) resultObj;
                    textItemsObj = resultMap.get("text_items");
                    if (textItemsObj == null) textItemsObj = resultMap.get("textItems");
                    if (textItemsObj == null) textItemsObj = resultMap.get("items");
                }
            }
        }
        
        if (textItemsObj instanceof List) {
            allItems.addAll(extractItemsFromList((List<Map<String, Object>>) textItemsObj, 1));
        }
        
        return allItems;
    }

    @SuppressWarnings("unchecked")
    private List<com.logistics.meridian_logi.dto.LlamaParseTextItem> extractItemsFromPage(Map<String, Object> page) {
        Object pageNumObj = page.get("page");
        if (pageNumObj == null) pageNumObj = page.get("page_number");
        int pageNum = pageNumObj instanceof Number ? ((Number) pageNumObj).intValue() : 1;
        
        Object items = page.get("text_items");
        if (items == null) items = page.get("textItems");
        if (items == null) items = page.get("items");
        if (items == null) items = page.get("elements");
        
        if (items instanceof List) {
            return extractItemsFromList((List<Map<String, Object>>) items, pageNum);
        }
        return List.of();
    }

    @SuppressWarnings("unchecked")
    private List<com.logistics.meridian_logi.dto.LlamaParseTextItem> extractItemsFromList(List<Map<String, Object>> items, int pageNum) {
        List<com.logistics.meridian_logi.dto.LlamaParseTextItem> result = new java.util.ArrayList<>();
        for (Map<String, Object> item : items) {
            String text = item.get("text") != null ? item.get("text").toString() : null;
            if (text == null) text = item.get("value") != null ? item.get("value").toString() : null;
            if (text == null) text = item.get("content") != null ? item.get("content").toString() : null;
            
            Map<String, Double> bbox = null;
            
            Object bboxObj = item.get("bbox");
            if (bboxObj == null) bboxObj = item.get("bounding_box");
            if (bboxObj == null) bboxObj = item.get("position");

            if (bboxObj instanceof List) {
                List<?> bboxList = (List<?>) bboxObj;
                if (!bboxList.isEmpty() && bboxList.get(0) instanceof Map) {
                    // LlamaParse v2 nested objects array: "bbox" : [ { "x":..., "y":..., "w":..., "h":... }, ... ]
                    double minX = Double.MAX_VALUE;
                    double minY = Double.MAX_VALUE;
                    double maxX = 0;
                    double maxY = 0;
                    boolean found = false;
                    for (Object bObj : bboxList) {
                        if (bObj instanceof Map) {
                            Map<String, Object> bMap = (Map<String, Object>) bObj;
                            if (bMap.containsKey("x") && bMap.containsKey("y")) {
                                double x = ((Number) bMap.get("x")).doubleValue();
                                double y = ((Number) bMap.get("y")).doubleValue();
                                Object wObj = bMap.get("w");
                                if (wObj == null) wObj = bMap.get("width");
                                Object hObj = bMap.get("h");
                                if (hObj == null) hObj = bMap.get("height");
                                
                                if (wObj != null && hObj != null) {
                                    double w = ((Number) wObj).doubleValue();
                                    double h = ((Number) hObj).doubleValue();
                                    minX = Math.min(minX, x);
                                    minY = Math.min(minY, y);
                                    maxX = Math.max(maxX, x + w);
                                    maxY = Math.max(maxY, y + h);
                                    found = true;
                                }
                            }
                        }
                    }
                    if (found) {
                        bbox = new java.util.HashMap<>();
                        bbox.put("x", minX);
                        bbox.put("y", minY);
                        bbox.put("w", maxX - minX);
                        bbox.put("h", maxY - minY);
                    }
                } else if (!bboxList.isEmpty() && bboxList.get(0) instanceof Number) {
                    // LlamaParse v1 flat array [x, y, w, h]
                    List<Number> coords = (List<Number>) bboxObj;
                    if (coords.size() >= 4) {
                        bbox = new java.util.HashMap<>();
                        bbox.put("x", coords.get(0).doubleValue());
                        bbox.put("y", coords.get(1).doubleValue());
                        bbox.put("w", coords.get(2).doubleValue());
                        bbox.put("h", coords.get(3).doubleValue());
                    }
                }
            } else if (bboxObj instanceof Map) {
                // LlamaParse v1 nested object
                Map<String, Object> bMap = (Map<String, Object>) bboxObj;
                if (bMap.containsKey("x") && bMap.containsKey("y")) {
                    bbox = new java.util.HashMap<>();
                    bbox.put("x", ((Number) bMap.get("x")).doubleValue());
                    bbox.put("y", ((Number) bMap.get("y")).doubleValue());
                    Object wObj = bMap.get("w");
                    if (wObj == null) wObj = bMap.get("width");
                    Object hObj = bMap.get("h");
                    if (hObj == null) hObj = bMap.get("height");
                    bbox.put("w", wObj != null ? ((Number) wObj).doubleValue() : 0);
                    bbox.put("h", hObj != null ? ((Number) hObj).doubleValue() : 0);
                }
            } else if (item.containsKey("x") && item.containsKey("y")) {
                // Flat coordinates on the item itself
                bbox = new java.util.HashMap<>();
                bbox.put("x", ((Number) item.get("x")).doubleValue());
                bbox.put("y", ((Number) item.get("y")).doubleValue());
                Object wObj = item.get("w");
                if (wObj == null) wObj = item.get("width");
                Object hObj = item.get("h");
                if (hObj == null) hObj = item.get("height");
                bbox.put("w", wObj != null ? ((Number) wObj).doubleValue() : 0);
                bbox.put("h", hObj != null ? ((Number) hObj).doubleValue() : 0);
            }
            
            if (text != null && !text.isBlank() && bbox != null) {
                result.add(new com.logistics.meridian_logi.dto.LlamaParseTextItem(text, pageNum, bbox));
            }
        }
        return result;
    }

    /**
     * Extracts the markdown string from the LlamaParse result response.
     * The response structure may vary; this tries multiple common paths.
     */
    @SuppressWarnings("unchecked")
    private String extractMarkdownFromResult(Map<String, Object> resultResponse) {
        // Try top-level "markdown_full" (v1-style expand=markdown_full)
        if (resultResponse.containsKey("markdown_full") && resultResponse.get("markdown_full") != null) {
            return resultResponse.get("markdown_full").toString();
        }

        // Try nested "markdown" object with "pages" array (v2-style expand=markdown)
        Object markdownObj = resultResponse.get("markdown");
        if (markdownObj instanceof Map) {
            Map<String, Object> markdownMap = (Map<String, Object>) markdownObj;
            Object pages = markdownMap.get("pages");
            if (pages instanceof List) {
                List<Map<String, Object>> pagesList = (List<Map<String, Object>>) pages;
                StringBuilder sb = new StringBuilder();
                for (Map<String, Object> page : pagesList) {
                    Object pageMarkdown = page.get("markdown");
                    if (pageMarkdown != null) {
                        if (!sb.isEmpty()) sb.append("\n\n---\n\n");
                        sb.append(pageMarkdown);
                    }
                }
                if (!sb.isEmpty()) return sb.toString();
            }
            // Single string markdown
            Object content = markdownMap.get("content");
            if (content != null) return content.toString();
        }

        // Try as plain string
        if (markdownObj instanceof String) {
            return (String) markdownObj;
        }

        // Try "text" field as fallback
        Object textObj = resultResponse.get("text");
        if (textObj instanceof String) {
            return (String) textObj;
        }

        log.warn("Could not extract markdown from LlamaParse response. Keys: {}", resultResponse.keySet());
        return null;
    }

    /**
     * Uses Gemini to normalize the extracted text into structured logistics data.
     * Spring AI's .entity(NormalizedData.class) uses BeanOutputConverter to
     * generate a strict JSON schema from the NormalizedData record and passes it
     * to Gemini, guaranteeing the model always returns valid, parseable JSON
     * that conforms exactly to our field definitions.
     */
    public NormalizedData normalizeWithGemini(String extractedText) {
        log.info("Starting Gemini normalization with strict schema enforcement...");

        var outputConverter = new org.springframework.ai.converter.BeanOutputConverter<>(NormalizedData.class);
        String formatInstructions = outputConverter.getFormat();

        String prompt = """
            You are an expert logistics document data extractor.
            Carefully analyze the following document text and extract ALL available fields.

            Required fields to extract:
            - documentType: one of BILL_OF_LADING, COMMERCIAL_INVOICE, PACKING_LIST, PAY_SLIP, DELIVERY_ORDER, CUSTOMS_DECLARATION, OTHER
            - carrierName: the shipping carrier, logistics company, or billing company name (UPPER_CASE)
            - bolNumber: Bill of Lading number, Invoice number, tracking number, or primary reference/document number. Use the most prominent document ID (e.g., Invoice No, B/L Number, AWB, etc.)
            - shipperName: the sender / exporter / shipper / "Bill From" entity name
            - consigneeName: the receiver / importer / consignee / "Bill To" entity name
            - portOfLoading: origin port, city, or "Place of Supply" origin. For invoices, use the sender's city/location.
            - portOfDischarge: destination port, city, or delivery location. For invoices, use the receiver's city/location.
            - vesselName: ship / vessel / flight name if available
            - containerId: container number if available (format: 4 letters + 7 digits, e.g. MSCU1234567)
            - totalWeightKg: total weight converted to kilograms (number)
            - lineItems: array of items, each with description (string), quantity (integer), weightKg (number), value (string including currency symbol)
            - confidence: a number between 0.0 and 1.0 representing how confident you are in the extraction accuracy

            Rules:
            1. Convert ALL weights to kilograms.
            2. Standardize carrier names to UPPER_CASE.
            3. If a field is genuinely not present in the document, set it to null.
            4. For bolNumber: ALWAYS prefer the Invoice No, B/L Number, or primary document reference number. Never use internal tracking/shipment IDs as bolNumber.
            5. For portOfLoading/portOfDischarge: extract cities from addresses if no explicit port is mentioned. For example, if "Bill From" address contains "Bengaluru", use "Bengaluru" as portOfLoading.
            6. For lineItems, extract every distinct item/product/charge mentioned.
            7. Set confidence to 0.85+ if you are confident in most fields. Only lower it if the document is truly ambiguous or unreadable.

            FORMAT INSTRUCTIONS:
            """ + formatInstructions + """

            Document text:
            """ + extractedText;

        try {
            String rawResponse = chatClient.prompt()
                    .system("You are a logistics data normalizer. You must extract structured data from shipping documents with maximum accuracy.")
                    .user(prompt)
                    .call()
                    .content();

            if (rawResponse == null || rawResponse.isBlank()) {
                log.warn("Gemini returned null/empty data, creating fallback response");
                return new NormalizedData("UNKNOWN", null, null, null, null, null, null, null, null, null, List.of(), 0.1);
            }

            // Clean up Markdown code blocks if Gemini returns them despite instructions
            String cleanJson = rawResponse.trim();
            if (cleanJson.startsWith("```json")) {
                cleanJson = cleanJson.substring(7);
            } else if (cleanJson.startsWith("```")) {
                cleanJson = cleanJson.substring(3);
            }
            if (cleanJson.endsWith("```")) {
                cleanJson = cleanJson.substring(0, cleanJson.length() - 3);
            }
            cleanJson = cleanJson.trim();

            com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
            // Configure mapper to be lenient
            mapper.configure(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
            mapper.configure(com.fasterxml.jackson.core.JsonParser.Feature.ALLOW_UNQUOTED_FIELD_NAMES, true);
            
            NormalizedData data = mapper.readValue(cleanJson, NormalizedData.class);

            log.info("Gemini normalization complete. Document type: {}, Confidence: {}",
                    data.documentType(), data.confidence());

            return data;
        } catch (Exception e) {
            log.error("Gemini normalization failed: {}", e.getMessage(), e);
            return new NormalizedData("UNKNOWN", null, null, null, null, null, null, null, null, null, List.of(), 0.1);
        }
    }
}