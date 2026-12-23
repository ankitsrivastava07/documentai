package com.documentai.service;

import com.documentai.entity.DocumentMetadata;
import com.documentai.entity.DocumentStatus;
import com.documentai.repository.DocumentMetadataRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;

@Service
public class DocumentProcessingService {

    private static final Logger log =
            LoggerFactory.getLogger(DocumentProcessingService.class);

    private final DocumentMetadataRepository metadataRepository;
    private final TextExtractorService textExtractorService;
    private final LlmSummarizationService summarizationService;

    public DocumentProcessingService(
            DocumentMetadataRepository metadataRepository,
            TextExtractorService textExtractorService,
            LlmSummarizationService summarizationService) {

        this.metadataRepository = metadataRepository;
        this.textExtractorService = textExtractorService;
        this.summarizationService = summarizationService;
    }

    public void processDocument(String documentId) {

        DocumentMetadata metadata = metadataRepository.findById(documentId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Document metadata not found for id " + documentId));

        // SQS may redeliver messages; avoid repeating a completed Gemini job.
        if (metadata.getStatus() == DocumentStatus.COMPLETED) {
            log.info("Document {} is already COMPLETED; skipping duplicate SQS message",
                    documentId);
            return;
        }

        try {
            // Mark document as PROCESSING
            metadata.setStatus(DocumentStatus.PROCESSING);
            metadata.setErrorMessage(null);
            metadata.setUpdatedAt(Instant.now());
            metadataRepository.save(metadata);

            log.info("Document {} status updated to PROCESSING", documentId);

            // Extract document text
            metadata.setStatus(DocumentStatus.EXTRACTING);
            metadata.setUpdatedAt(Instant.now());
            metadataRepository.save(metadata);

            log.info("Document {} status updated to EXTRACTING", documentId);

            String extractedText = textExtractorService.extractTextFromS3Object(
                    metadata.getS3Bucket(),
                    metadata.getS3Key());

            if (extractedText == null || extractedText.isBlank()) {
                throw new IllegalStateException(
                        "No readable text was extracted from the document");
            }

            metadata.setOriginalText(extractedText);
            metadata.setExtractedTextLength(extractedText.length());
            metadata.setStatus(DocumentStatus.SUMMARIZING);
            metadata.setUpdatedAt(Instant.now());
            metadataRepository.save(metadata);

            log.info("Document {} status updated to SUMMARIZING", documentId);

            // Generate summary and key points
            LlmSummarizationService.DocumentInsights insights =
                    summarizationService.generateInsights(extractedText);

            metadata.setSummary(insights.summary());
            metadata.setKeyPoints(insights.keyPoints());

            if (metadata.getTitle() == null || metadata.getTitle().isBlank()) {
                metadata.setTitle(metadata.getFileName());
            }

            // Mark document as COMPLETED
            metadata.setStatus(DocumentStatus.COMPLETED);
            metadata.setErrorMessage(null);
            metadata.setUpdatedAt(Instant.now());
            metadata.setProcessedAt(Instant.now());
            metadataRepository.save(metadata);

            log.info("Document {} processing completed successfully", documentId);

        } catch (RuntimeException exception) {

            metadata.setStatus(DocumentStatus.FAILED);
            metadata.setErrorMessage(
                    "Document processing failed. Please retry.");
            metadata.setUpdatedAt(Instant.now());
            metadataRepository.save(metadata);

            log.error("Document {} processing failed", documentId, exception);

            throw exception;
        }
    }
}
