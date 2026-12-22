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

import java.time.Instant;
import java.util.NoSuchElementException;

import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;

@Service
public class KafkaConsumerService {
    private final Logger logger = LoggerFactory.getLogger(KafkaConsumerService.class);

    private final DocumentMetadataRepository documentMetadataRepository;
    private final TextExtractorService textExtractorService;
    private final LlmSummarizationService llmSummarizationService;
    private final S3Client s3Client;

    @Value("${aws.s3.bucket}")
    private String bucketName;

    public KafkaConsumerService(
            DocumentMetadataRepository documentMetadataRepository,
            TextExtractorService textExtractorService,
            LlmSummarizationService llmSummarizationService,
            S3Client s3Client) {

        this.documentMetadataRepository = documentMetadataRepository;
        this.textExtractorService = textExtractorService;
        this.llmSummarizationService = llmSummarizationService;
        this.s3Client = s3Client;
    }

    @KafkaListener(topics = "documentai-file-events-topic", groupId = "file-group")
    public void consume(String event) throws JsonProcessingException {

        ObjectMapper mapper = new ObjectMapper();
        DocumentUploadedEvent documentUploadedEvent =
                mapper.readValue(event, DocumentUploadedEvent.class);

        logger.info("Received event {}", documentUploadedEvent);

        DocumentMetadata entity =
                documentMetadataRepository.findById(documentUploadedEvent.getId())
                        .orElseThrow(() -> new NoSuchElementException(
                                "No document found with id: " + documentUploadedEvent.getId()));

        try {
            String content;
            if (entity.getContentType() != null
                    && entity.getContentType().startsWith("image/")) {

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
                throw new IllegalStateException(
                        "Text extraction returned empty content for document: "
                                + documentUploadedEvent.getId()
                );
            }

            logger.info("Extracted text length: {}", content.length());

            var insights = llmSummarizationService.generateInsights(content);
            String summary = insights.summary();

            if (summary == null || summary.isBlank()) {
                throw new IllegalStateException(
                        "AI summarization returned empty result for document: "
                                + documentUploadedEvent.getId()
                );
            }

            if (entity.getTitle() == null || entity.getTitle().isBlank()) {
                entity.setTitle(entity.getFileName());
            }

            // Save extracted text
            entity.setOriginalText(content);
            entity.setExtractedTextLength(content.length());

            // Save summary separately
            entity.setSummary(summary);

            // Save key points as a separate list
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

            entity.setStatus(DocumentStatus.FAILED);
            entity.setErrorMessage(e.getMessage());
            entity.setUpdatedAt(Instant.now());

            documentMetadataRepository.save(entity);

            logger.info("Error occurred while sending event", e);
        }
    }
}