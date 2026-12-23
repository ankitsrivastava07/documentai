package com.documentai.kafka.listener;

import com.documentai.dto.DocumentUploadedEvent;
import com.documentai.entity.DocumentMetadata;
import com.documentai.entity.DocumentStatus;
import com.documentai.repository.DocumentMetadataRepository;
import com.documentai.service.LlmSummarizationService;
import com.documentai.service.TextExtractorService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;

import java.time.Instant;
import java.util.NoSuchElementException;

@Service
public class KafkaConsumerService {

    private static final String EMPTY_TEXT_USER_MSG =
            "No readable text was found in this document. Please upload a text-based PDF or clear image.";
    private static final String EMPTY_SUMMARY_USER_MSG =
            "We couldn't generate a summary for this document. Please try uploading a shorter or clearer file.";
    private static final String GENERIC_FAILED_USER_MSG =
            "Document processing failed. Please try again later.";

    private final Logger logger = LoggerFactory.getLogger(KafkaConsumerService.class);

    private final DocumentMetadataRepository documentMetadataRepository;
    private final TextExtractorService textExtractorService;
    private final LlmSummarizationService llmSummarizationService;
    private final S3Client s3Client;
    private final ObjectMapper objectMapper;

    @Value("${aws.s3.bucket}")
    private String bucketName;

    public KafkaConsumerService(
            DocumentMetadataRepository documentMetadataRepository,
            TextExtractorService textExtractorService,
            LlmSummarizationService llmSummarizationService,
            S3Client s3Client,
            ObjectMapper objectMapper) {
        this.documentMetadataRepository = documentMetadataRepository;
        this.textExtractorService = textExtractorService;
        this.llmSummarizationService = llmSummarizationService;
        this.s3Client = s3Client;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = "documentai-file-events-topic", groupId = "file-group")
    public void consume(String event) throws JsonProcessingException {
        DocumentUploadedEvent documentUploadedEvent =
                objectMapper.readValue(event, DocumentUploadedEvent.class);

        logger.info("Received event for documentId={}, s3Key={}",
                documentUploadedEvent.getId(),
                documentUploadedEvent.getS3Key());

        DocumentMetadata entity = documentMetadataRepository.findById(documentUploadedEvent.getId())
                .orElseThrow(() -> new NoSuchElementException(
                        "No document found with id: " + documentUploadedEvent.getId()));

        try {
            String content;
            if (entity.getContentType() != null && entity.getContentType().startsWith("image/")) {
                logger.info("Processing image document: {}", entity.getFileName());

                byte[] imageBytes = s3Client.getObjectAsBytes(
                        GetObjectRequest.builder()
                                .bucket(bucketName)
                                .key(documentUploadedEvent.getS3Key())
                                .build()
                ).asByteArray();

                content = llmSummarizationService.extractTextFromImage(
                        imageBytes,
                        entity.getContentType()
                );
            } else {
                logger.info("Processing non-image document: {}", entity.getFileName());

                content = textExtractorService.extractTextFromS3(
                        bucketName,
                        documentUploadedEvent.getS3Key()
                );
            }

            if (content == null || content.isBlank()) {
                markFailed(entity, EMPTY_TEXT_USER_MSG);
                logger.warn("Empty extracted content for documentId={}", entity.getId());
                return;
            }

            logger.info("Extracted text length: {} for documentId={}", content.length(), entity.getId());

            var insights = llmSummarizationService.generateInsights(content);
            String summary = insights != null ? insights.summary() : null;

            if (summary == null || summary.isBlank()) {
                markFailed(entity, EMPTY_SUMMARY_USER_MSG);
                logger.warn("Empty AI summary for documentId={}, extractedChars={}",
                        entity.getId(), content.length());
                return;
            }

            if (entity.getTitle() == null || entity.getTitle().isBlank()) {
                entity.setTitle(entity.getFileName());
            }

            entity.setOriginalText(content);
            entity.setExtractedTextLength(content.length());
            entity.setSummary(summary);
            entity.setKeyPoints(insights.keyPoints());
            entity.setStatus(DocumentStatus.COMPLETED);
            entity.setProcessedAt(Instant.now());
            entity.setUpdatedAt(Instant.now());
            entity.setErrorMessage(null);

            documentMetadataRepository.save(entity);

            logger.info("Document processing completed successfully. ID: {}, Title: {}, Text length: {}",
                    entity.getId(),
                    entity.getTitle(),
                    entity.getExtractedTextLength());

        } catch (Exception e) {
            markFailed(entity, GENERIC_FAILED_USER_MSG);
            logger.error("Error processing documentId={}", entity.getId(), e);
        }
    }

    private void markFailed(DocumentMetadata entity, String userMessage) {
        entity.setStatus(DocumentStatus.FAILED);
        entity.setErrorMessage(userMessage);
        entity.setUpdatedAt(Instant.now());
        documentMetadataRepository.save(entity);
    }
}