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

    private static final int MAX_INPUT_CHARS = 30_000;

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

    public DocumentInsights generateInsights(String extractedText) {

        if (extractedText == null || extractedText.isBlank()) {
            throw new IllegalArgumentException("Extracted text must not be empty");
        }

        String boundedText = extractedText.length() > MAX_INPUT_CHARS
                ? extractedText.substring(0, MAX_INPUT_CHARS)
                : extractedText;

        Map<String, Object> payload = Map.of(
                "system_instruction", Map.of(
                        "parts", List.of(Map.of(
                                "text", """
                                        You are a professional document summarization assistant.
                                        
                                        Analyze the provided document and return valid JSON only.
                                        Do not return Markdown code fences.
                                        Do not add any explanation outside the JSON.
                                        
                                        Required JSON structure:
                                        {
                                          "summary": "A clear and concise document summary",
                                          "keyPoints": [
                                            "Important point 1",
                                            "Important point 2",
                                            "Important point 3"
                                          ]
                                        }
                                        
                                        Rules:
                                        1. Write a meaningful and concise summary.
                                        2. Extract 5 to 10 key points when the document
                                           contains sufficient information.
                                        3. Use simple and understandable language.
                                        4. Preserve important technical details and terminology.
                                        5. Do not invent information that is not in the document.
                                        6. Return keyPoints as a JSON array of strings.
                                        """
                        ))
                ),
                "contents", List.of(Map.of(
                        "role", "user",
                        "parts", List.of(Map.of(
                                "text", "Analyze this document and generate the summary and key points:\n\n"
                                        + boundedText
                        ))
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
                throw new IllegalStateException("Gemini returned an empty insights response");
            }

            // Remove Markdown code fences if Gemini includes them.
            result = result.trim();

            if (result.startsWith("```json")) {
                result = result.substring(7).trim();
            } else if (result.startsWith("```")) {
                result = result.substring(3).trim();
            }

            if (result.endsWith("```")) {
                result = result.substring(0, result.length() - 3).trim();
            }

            String jsonResponse = extractJson(result);
            ObjectMapper lenientMapper = objectMapper.copy();

            lenientMapper.enable(
                    JsonReadFeature.ALLOW_UNESCAPED_CONTROL_CHARS.mappedFeature()
            );
            DocumentInsights insights = lenientMapper.readValue(
                    jsonResponse,
                    DocumentInsights.class
            );
            if (insights.summary() == null || insights.summary().isBlank()) {
                throw new IllegalStateException("Gemini returned an empty summary");
            }

            if (insights.keyPoints() == null || insights.keyPoints().isEmpty()) {
                throw new IllegalStateException("Gemini returned no key points");
            }

            return insights;

        } catch (RestClientResponseException ex) {
            throw new IllegalStateException(
                    "Gemini API error (" + ex.getStatusCode()
                            + "): " + ex.getResponseBodyAsString(),
                    ex
            );
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException(
                    "Failed to parse Gemini insights JSON response",
                    ex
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