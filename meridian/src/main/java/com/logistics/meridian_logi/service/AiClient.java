package com.logistics.meridian_logi.service;

import com.logistics.meridian_logi.dto.NormalizedDocumentResponse;
import com.logistics.meridian_logi.dto.NormalizedData;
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
     * Parses a PDF using LlamaParse cloud API (v2).
     * Steps: 1) Upload file  2) Start parse job  3) Poll until complete  4) Return markdown
     */
    public String parsePdfToText(Resource fileResource) {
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
        log.info("Step 3/3: Polling for parse result...");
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

                String status = "UNKNOWN";
                if (resultResponse.containsKey("job") && resultResponse.get("job") instanceof Map) {
                    Map<String, Object> jobMap = (Map<String, Object>) resultResponse.get("job");
                    status = jobMap.getOrDefault("status", "UNKNOWN").toString();
                } else if (resultResponse.containsKey("status")) {
                    status = resultResponse.get("status").toString(); // Fallback for v1 or different structure
                }
                log.debug("Poll attempt {}/{}: status={}", attempt, MAX_POLL_ATTEMPTS, status);

                switch (status) {
                    case "COMPLETED":
                        String markdown = extractMarkdownFromResult(resultResponse);
                        if (markdown == null || markdown.isBlank()) {
                            log.warn("LlamaParse returned COMPLETED but empty markdown.");
                            return "## Empty Document\nNo text could be extracted by LlamaParse.";
                        }
                        log.info("LlamaParse extraction complete. Extracted {} characters of markdown.", markdown.length());
                        return markdown;

                    case "FAILED":
                        String error = resultResponse.getOrDefault("error", "Unknown error").toString();
                        throw new DocumentParsingException("LlamaParse parsing failed: " + error);

                    case "PENDING":
                    case "RUNNING":
                        // continue polling
                        break;

                    default:
                        log.warn("Unknown LlamaParse status: {}", status);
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
                // Continue polling on transient errors
            }
        }

        throw new DocumentParsingException("LlamaParse timed out after " + MAX_POLL_ATTEMPTS + " poll attempts (~" + (MAX_POLL_ATTEMPTS * POLL_INTERVAL.getSeconds()) + "s)");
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
     */
    public NormalizedDocumentResponse normalizeWithGemini(String extractedText) {
        log.info("Starting Gemini normalization...");

        String prompt = """
            You are an expert logistics data normalizer.
            Convert the following document text into a JSON object with these fields:
            - documentType: string (e.g., BILL_OF_LADING, COMMERCIAL_INVOICE, PACKING_LIST, PAY_SLIP, OTHER)
            - carrierName: string or null
            - bolNumber: string or null
            - totalWeightKg: number or null
            - lineItems: array of objects (description, quantity, weightKg, value)
            - confidence: number between 0.0 and 1.0

            Rules:
            1. Convert all weights to kilograms.
            2. Standardize carrier names to UPPER_CASE.
            3. If a field is completely missing, set it to null and adjust confidence accordingly.
            4. Return ONLY a valid JSON object, no other text.

            Document:
            """ + extractedText;

        try {
            NormalizedData data = chatClient.prompt()
                    .system("You are a logistics data normalizer. Always respond with valid JSON only.")
                    .user(prompt)
                    .call()
                    .entity(NormalizedData.class);

            if (data == null) {
                log.warn("Gemini returned null data, creating fallback response");
                return new NormalizedDocumentResponse("UNKNOWN", null, null, null, List.of(), 0.1);
            }

            log.info("Gemini normalization complete. Document type: {}, Confidence: {}",
                    data.documentType(), data.confidence());

            List<Map<String, Object>> lineItems = data.lineItems() != null
                    ? data.lineItems()
                    : List.of();

            return new NormalizedDocumentResponse(
                    data.documentType(),
                    data.carrierName(),
                    data.bolNumber(),
                    data.totalWeightKg(),
                    lineItems,
                    data.confidence() != null ? data.confidence() : 0.5
            );
        } catch (Exception e) {
            log.error("Gemini normalization failed: {}", e.getMessage(), e);
            return new NormalizedDocumentResponse(
                    "UNKNOWN",
                    null,
                    null,
                    null,
                    List.of(),
                    0.1
            );
        }
    }
}