import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

public class TestAPIs {
    public static void main(String[] args) throws Exception {
        // Read keys from environment (you can also hardcode them here to test quickly)
        String llamaKey = System.getenv("LLAMA_CLOUD_API_KEY");
        String geminiKey = System.getenv("GEMINI_API_KEY");

        System.out.println("--- Testing External APIs ---");
        
        if (llamaKey == null || llamaKey.isBlank()) {
            System.err.println("❌ LLAMA_CLOUD_API_KEY environment variable is not set.");
        } else {
            testLlamaParse(llamaKey);
        }

        System.out.println();

        if (geminiKey == null || geminiKey.isBlank()) {
            System.err.println("❌ GEMINI_API_KEY environment variable is not set.");
        } else {
            testGemini(geminiKey);
        }
    }

    private static void testLlamaParse(String apiKey) {
        System.out.println("Testing LlamaParse API...");
        try {
            // Configure to follow redirects (handles HTTP 307)
            HttpClient client = HttpClient.newBuilder()
                    .followRedirects(HttpClient.Redirect.ALWAYS)
                    .connectTimeout(Duration.ofSeconds(10))
                    .build();

            // We test the /api/v1/files endpoint just to see if our key is authorized.
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create("https://api.cloud.llamaindex.ai/api/v1/files/"))
                    .header("Authorization", "Bearer " + apiKey)
                    .header("Accept", "application/json")
                    .GET()
                    .build();

            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            
            if (response.statusCode() == 200) {
                 System.out.println("✅ LlamaParse API is reachable and key is accepted. (Status: 200)");
            } else if (response.statusCode() == 401 || response.statusCode() == 403) {
                 System.out.println("❌ LlamaParse API returned " + response.statusCode() + ": Key is unauthorized or invalid.");
            } else {
                 System.out.println("⚠️ LlamaParse API returned unexpected status: " + response.statusCode());
                 System.out.println("Response: " + response.body());
            }
        } catch (Exception e) {
            System.out.println("❌ Failed to connect to LlamaParse API: " + e.getMessage());
        }
    }

    private static void testGemini(String apiKey) {
        System.out.println("Testing Gemini API...");
        try {
            HttpClient client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(10))
                    .build();

            String requestBody = "{\"contents\":[{\"parts\":[{\"text\":\"Hello, are you there?\"}]}]}";

            // Note: Testing with gemini-2.5-flash, which is available in your account
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=" + apiKey))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                    .build();

            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() == 200) {
                 System.out.println("✅ Gemini API is reachable and key is valid. (Status: 200)");
                 // Extract a tiny snippet of response to prove it works
                 String body = response.body();
                 if(body.contains("\"text\":")) {
                    System.out.println("   Response received successfully.");
                 }
            } else if (response.statusCode() == 400 || response.statusCode() == 401 || response.statusCode() == 403 || response.statusCode() == 404) {
                 System.out.println("❌ Gemini API returned " + response.statusCode() + ": Key is likely invalid or model not found.");
                 System.out.println("   " + response.body());
            } else {
                 System.out.println("⚠️ Gemini API returned unexpected status: " + response.statusCode());
                 System.out.println("Response: " + response.body());
            }
        } catch (Exception e) {
            System.out.println("❌ Failed to connect to Gemini API: " + e.getMessage());
        }
    }
}
