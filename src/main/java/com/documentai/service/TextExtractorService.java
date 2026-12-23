package com.documentai.service;

import org.apache.tika.Tika;
import org.apache.tika.exception.TikaException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;

import java.io.IOException;
import java.io.InputStream;

@Service
public class TextExtractorService {

    private static final Logger log = LoggerFactory.getLogger(TextExtractorService.class);

    private final S3Client s3Client;
    private final Tika tika;

    public TextExtractorService(S3Client s3Client) {
        this.s3Client = s3Client;
        this.tika = new Tika();
    }

    /**
     * Extracts text from an uploaded MultipartFile (e.g., PDF, DOCX, TXT).
     */
    public String extractText(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Uploaded file must not be null or empty.");
        }
        try (InputStream inputStream = file.getInputStream()) {
            return parseStream(inputStream, file.getOriginalFilename());
        } catch (IOException e) {
            throw new RuntimeException("Failed to read uploaded file: " + file.getOriginalFilename(), e);
        }
    }

    /**
     * Extracts text from a document stored in Amazon S3.
     */
    public String extractTextFromS3Object(String bucket, String key) {
        GetObjectRequest request = GetObjectRequest.builder()
                .bucket(bucket)
                .key(key)
                .build();

        try (ResponseInputStream<GetObjectResponse> s3Object = s3Client.getObject(request)) {
            return parseStream(s3Object, key);
        } catch (IOException e) {
            throw new RuntimeException("Failed to read S3 object s3://" + bucket + "/" + key, e);
        }
    }

    private String parseStream(InputStream inputStream, String sourceName) {
        try {
            String extracted = tika.parseToString(inputStream);
            log.debug("Successfully extracted {} characters from {}", extracted.length(), sourceName);
            return extracted;
        } catch (IOException | TikaException e) {
            log.error("Failed to extract text using Apache Tika from {}", sourceName, e);
            throw new RuntimeException("Failed to extract text from " + sourceName, e);
        }
    }
}