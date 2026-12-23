package com.documentai.service;

import com.documentai.config.GeminiProperties;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.json.JsonReadFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class LlmSummarizationService {

    private final RestClient geminiRestClient;
    private final GeminiProperties props;
    private final ObjectMapper objectMapper;

    public LlmSummarizationService(
            @Qualifier("geminiRestClient") RestClient geminiRestClient,
            GeminiProperties props,
            ObjectMapper objectMapper
    ) {
        this.geminiRestClient = geminiRestClient;
        this.props = props;
        this.objectMapper = objectMapper;
    }

    public String extractTextFromImage(byte[] imageBytes, String mimeType) {

        if (imageBytes == null || imageBytes.length == 0) {
            throw new IllegalArgumentException("Image content must not be empty");
        }

        if (!List.of("image/png", "image/jpeg", "image/webp").contains(mimeType)) {
            throw new IllegalArgumentException("Unsupported image MIME type: " + mimeType);
        }

        String encodedImage = Base64.getEncoder().encodeToString(imageBytes);

        Map<String, Object> payload = Map.of(
                "system_instruction", Map.of(
                        "parts", List.of(Map.of(
                                "text", """
                                        You are a document OCR and understanding assistant.
                                        Read the image carefully.
                                        Extract all readable text.
                                        Preserve headings, paragraphs, and lists.
                                        Describe important visual information briefly.
                                        If text is unclear, say so rather than inventing it.
                                        """
                        ))
                ),
                "contents", List.of(Map.of(
                        "role", "user",
                        "parts", List.of(
                                Map.of(
                                        "text",
                                        "Extract all readable text and useful information from this image."
                                ),
                                Map.of(
                                        "inline_data",
                                        Map.of(
                                                "mime_type", mimeType,
                                                "data", encodedImage
                                        )
                                )
                        )
                ))
        );

        try {
            GenerateContentResponse response = geminiRestClient.post()
                    .uri("/models/{model}:generateContent", props.model())
                    .body(payload)
                    .retrieve()
                    .body(GenerateContentResponse.class);

            String result = extractText(response);

            if (result.isBlank()) {
                throw new IllegalStateException("Gemini returned no text for the image");
            }

            return result;

        } catch (RestClientResponseException ex) {
            throw new IllegalStateException(
                    "Gemini image API error (" + ex.getStatusCode()
                            + "): " + ex.getResponseBodyAsString(),
                    ex
            );
        }
    }

    private static final int CHUNK_SIZE_CHARS = 15_000;
    private static final int CHUNK_OVERLAP_CHARS = 1_000;

    public DocumentInsights generateInsights(String extractedText) {
        if (extractedText == null || extractedText.isBlank()) {
            throw new IllegalArgumentException("Extracted text must not be empty");
        }

        List<String> chunks = splitIntoChunks(extractedText);
        List<String> chunkSummaries = new java.util.ArrayList<>();

        for (int i = 0; i < chunks.size(); i++) {
            String chunkPrompt = """
                    Analyze this section of a larger document. This is section %d of %d.
                    Preserve important facts, names, dates, numbers, conditions, exceptions,
                    definitions, and technical details. Do not invent information.
                    Return concise notes that will help create an accurate whole-document summary.
                    
                    DOCUMENT SECTION:
                    %s
                    """.formatted(i + 1, chunks.size(), chunks.get(i));
            chunkSummaries.add(callGeminiForText(chunkPrompt));
        }

        String combinedNotes = String.join("\n\n--- SECTION NOTES ---\n\n", chunkSummaries);
        String finalPrompt = """
                You are a careful document analysis assistant. The input contains notes
                produced from every section of one document. Create a whole-document summary
                and 5 to 10 key points when the material supports them.
                Preserve important conditions, exceptions, figures, and technical terms.
                Do not add facts that are not present in the notes. If information is unclear,
                state that it is unclear. Return valid JSON only, no Markdown fences, using:
                {"summary":"...", "keyPoints":["...", "..."]}
                
                SECTION NOTES:
                %s
                """.formatted(combinedNotes);

        String result = callGeminiForText(finalPrompt).trim();
        String jsonResponse = extractJson(result);
        ObjectMapper lenientMapper = objectMapper.copy();
        lenientMapper.enable(JsonReadFeature.ALLOW_UNESCAPED_CONTROL_CHARS.mappedFeature());

        try {
            DocumentInsights insights = lenientMapper.readValue(jsonResponse, DocumentInsights.class);
            if (insights.summary() == null || insights.summary().isBlank()) {
                throw new IllegalStateException("Gemini returned an empty summary");
            }
            if (insights.keyPoints() == null || insights.keyPoints().isEmpty()) {
                throw new IllegalStateException("Gemini returned no key points");
            }
            return insights;
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to parse Gemini insights JSON response", ex);
        }
    }

    private List<String> splitIntoChunks(String text) {
        List<String> chunks = new java.util.ArrayList<>();
        int start = 0;
        while (start < text.length()) {
            int end = Math.min(start + CHUNK_SIZE_CHARS, text.length());
            if (end < text.length()) {
                int paragraphBreak = text.lastIndexOf("\n\n", end);
                if (paragraphBreak > start + (CHUNK_SIZE_CHARS / 2)) {
                    end = paragraphBreak;
                } else {
                    int sentenceBreak = text.lastIndexOf(". ", end);
                    if (sentenceBreak > start + (CHUNK_SIZE_CHARS / 2)) {
                        end = sentenceBreak + 1;
                    }
                }
            }
            chunks.add(text.substring(start, end).trim());
            if (end >= text.length()) {
                break;
            }
            start = Math.max(end - CHUNK_OVERLAP_CHARS, start + 1);
        }
        return chunks;
    }

    private String callGeminiForText(String prompt) {
        Map<String, Object> payload = Map.of(
                "system_instruction", Map.of(
                        "parts", List.of(Map.of(
                                "text", "You are a careful document analysis assistant. Use only the supplied text. Do not invent facts."
                        ))
                ),
                "contents", List.of(Map.of(
                        "role", "user",
                        "parts", List.of(Map.of("text", prompt))
                ))
        );

        try {
            GenerateContentResponse response = geminiRestClient.post()
                    .uri("/models/{model}:generateContent", props.model())
                    .body(payload)
                    .retrieve()
                    .body(GenerateContentResponse.class);
            String result = extractText(response);
            if (result.isBlank()) {
                throw new IllegalStateException("Gemini returned an empty response");
            }
            return result;
        } catch (RestClientResponseException ex) {
            throw new IllegalStateException(
                    "Gemini API error (" + ex.getStatusCode() + "): " + ex.getResponseBodyAsString(), ex
            );
        }
    }

    // Kept for compatibility with existing code that calls summarize().
    public String summarize(String extractedText) {

        DocumentInsights insights = generateInsights(extractedText);

        return """
                ## Summary
                
                %s
                
                ## Key Points
                
                %s
                """.formatted(
                insights.summary(),
                insights.keyPoints().stream()
                        .map(point -> "- " + point)
                        .collect(Collectors.joining("\n"))
        );
    }

    private String extractText(GenerateContentResponse response) {

        if (response == null
                || response.candidates() == null
                || response.candidates().isEmpty()) {
            return "";
        }

        Candidate first = response.candidates().get(0);

        if (first.content() == null || first.content().parts() == null) {
            return "";
        }

        return first.content().parts().stream()
                .map(Part::text)
                .filter(t -> t != null && !t.isBlank())
                .collect(Collectors.joining("\n"))
                .trim();
    }

    public record DocumentInsights(
            String summary,
            List<String> keyPoints
    ) {
    }

    private String extractJson(String response) {

        if (response == null || response.isBlank()) {
            throw new IllegalStateException("Gemini returned empty response");
        }

        String cleaned = response.trim();

        // Remove Markdown code fences
        if (cleaned.startsWith("```")) {
            cleaned = cleaned.replaceFirst("^```(?:json)?\\s*", "");
            cleaned = cleaned.replaceFirst("\\s*```$", "");
        }

        // Extract JSON object if extra text exists
        int start = cleaned.indexOf("{");
        int end = cleaned.lastIndexOf("}");

        if (start >= 0 && end > start) {
            cleaned = cleaned.substring(start, end + 1);
        }

        return cleaned;
    }

    public record GenerateContentResponse(List<Candidate> candidates) {
    }

    public record Candidate(Content content) {
    }

    public record Content(List<Part> parts) {
    }

    public record Part(String text) {
    }
}
