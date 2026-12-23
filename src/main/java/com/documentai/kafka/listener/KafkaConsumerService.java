package com.documentai.kafka.listener;

import com.documentai.dto.DocumentUploadedEvent;
import com.documentai.entity.DocumentMetadata;
import com.documentai.entity.DocumentStatus;
import com.documentai.exception.exp.EmptyDocumentContentException;
import com.documentai.exception.exp.EmptySummaryException;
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

        try {

            DocumentUploadedEvent documentUploadedEvent =
                    objectMapper.readValue(event, DocumentUploadedEvent.class);

            logger.info("Received event for documentId={}, " +
                            "s3Key={}",
                    documentUploadedEvent.getId(),
                    documentUploadedEvent.getS3Key());

            DocumentMetadata entity = documentMetadataRepository.findById(documentUploadedEvent.getId())
                    .orElseThrow(() -> new NoSuchElementException(
                            "No document found with id: " + documentUploadedEvent.getId()));

            updateStatus(entity, DocumentStatus.EXTRACTING);

            String result;
            if (entity.getContentType() != null && entity.getContentType().startsWith("image/")) {
                logger.info("Processing image document: {}", entity.getFileName());

                byte[] imageBytes = s3Client.getObjectAsBytes(
                        GetObjectRequest.builder()
                                .bucket(bucketName)
                                .key(documentUploadedEvent.getS3Key())
                                .build()
                ).asByteArray();

                long startTime = System.currentTimeMillis();
                System.out.println("Start Time ------>>>>>>>>>>>> " + startTime);
                result = llmSummarizationService.extractTextFromImage(
                        imageBytes,
                        entity.getContentType()
                );
                long endTime = System.currentTimeMillis();
                System.out.println("Difference ------>>>>>>>>>>>> " + (endTime - startTime));
            } else {
                logger.info("Processing non-image document: {}", entity.getFileName());

                result = textExtractorService.extractTextFromS3Object(
                        bucketName,
                        documentUploadedEvent.getS3Key()
                );
            }

            if (result == null || result.isBlank()) {
                throw new EmptyDocumentContentException(
                        "Text extraction returned empty content for document: " + documentUploadedEvent.getId()
                );
            }

            logger.info("Extracted text length: {} for documentId={}", result.length(), entity.getId());

            updateStatus(entity, DocumentStatus.SUMMARIZING);

            var insights = llmSummarizationService.generateInsights(result);
            String summary = (insights != null) ? insights.summary() : null;

            if (summary == null || summary.isBlank()) {
                throw new EmptySummaryException(
                        "AI summarization returned empty result for document: " + documentUploadedEvent.getId()
                );
            }

            if (entity.getTitle() == null || entity.getTitle().isBlank()) {
                entity.setTitle(entity.getFileName());
            }

            entity.setOriginalText(result);
            entity.setExtractedTextLength(result.length());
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
            logger.error("Error while processing the document", e);

        }
    }

    private void updateStatus(DocumentMetadata entity, DocumentStatus status) {
        entity.setStatus(status);
        entity.setUpdatedAt(Instant.now());
        documentMetadataRepository.save(entity);
    }
}