package com.documentai.service;

import com.documentai.config.GeminiProperties;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.List;
import java.util.Base64;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class LlmSummarizationService {

    private static final int MAX_INPUT_CHARS = 30_000;

    private final RestClient geminiRestClient;
    private final GeminiProperties props;

    public LlmSummarizationService(
            @Qualifier("geminiRestClient") RestClient geminiRestClient,
            GeminiProperties props
    ) {
        this.geminiRestClient = geminiRestClient;
        this.props = props;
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
                "system_instruction", Map.of("parts", List.of(Map.of(
                        "text", "You are a document OCR and understanding assistant. Read the image or screenshot carefully. Extract all readable text, preserve headings and lists, and describe important visual information briefly. If text is unclear, say so rather than inventing it."
                ))),
                "contents", List.of(Map.of(
                        "role", "user",
                        "parts", List.of(
                                Map.of("text", "Extract the readable text and useful information from this image or screenshot."),
                                Map.of("inline_data", Map.of("mime_type", mimeType, "data", encodedImage))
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
                    "Gemini image API error (" + ex.getStatusCode() + "): " + ex.getResponseBodyAsString(), ex);
        }
    }

    public String summarize(String extractedText) {
        if (extractedText == null || extractedText.isBlank()) {
            return "";
        }

        String boundedText = extractedText.length() >
                MAX_INPUT_CHARS
                ? extractedText.substring(0, MAX_INPUT_CHARS)
                : extractedText;

        Map<String, Object> payload = Map.of(
                "system_instruction", Map.of(
                        "parts", List.of(Map.of(
                                "text", "You are a " +
                                        "concise document summarization " +
                                        "service. Return a clear summary and key bullet points."
                        ))
                ),
                "contents", List.of(Map.of(
                        "role", "user",
                        "parts", List.of(Map.of(
                                "text", "Summarize the following document:\n\n" + boundedText
                        ))
                ))
        );

        try {
            GenerateContentResponse response = geminiRestClient.post()
                    .uri("/models/{model}:generateContent", props.model())
                    .body(payload)
                    .retrieve()
                    .body(GenerateContentResponse.class);

            return extractText(response);
        } catch (RestClientResponseException ex) {
            throw new IllegalStateException(
                    "Gemini API error (" + ex.getStatusCode() + "): " + ex.getResponseBodyAsString(),
                    ex
            );
        }
    }

    private String extractText(GenerateContentResponse response) {
        if (response == null || response.candidates() == null || response.candidates().isEmpty()) {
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

    public record GenerateContentResponse(List<Candidate> candidates) {
    }

    public record Candidate(Content content) {
    }

    public record Content(List<Part> parts) {
    }

    public record Part(String text) {
    }
}