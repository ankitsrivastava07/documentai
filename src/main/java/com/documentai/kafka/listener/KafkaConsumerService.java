package com.documentai.kafka.listener;

import com.documentai.dto.DocumentUploadedEvent;
import com.documentai.entity.DocumentMetadata;
import com.documentai.entity.DocumentStatus;
import com.documentai.repository.DocumentMetadataRepository;
import com.documentai.service.LlmSummarizationService;
import com.documentai.service.TextExtractorService;
import com.fasterxml.jackson.core.JsonProcessingException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.NoSuchElementException;

import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;

@Service
public class KafkaConsumerService {

    private Logger logger = LoggerFactory.getLogger(KafkaConsumerService.class);
    private final DocumentMetadataRepository documentMetadataRepository;
    private final TextExtractorService textExtractorService;
    @Value("${aws.s3.bucket}")
    private String bucketName;
    private final LlmSummarizationService llmSummarizationService;
    private final S3Client s3Client;

    public KafkaConsumerService(DocumentMetadataRepository documentMetadataRepository,
                                TextExtractorService textExtractorService,
                                LlmSummarizationService llmSummarizationService, S3Client s3Client) {
        this.documentMetadataRepository = documentMetadataRepository;
        this.textExtractorService = textExtractorService;
        this.llmSummarizationService = llmSummarizationService;
        this.s3Client = s3Client;
    }

    @KafkaListener(topics = "documentai-file-events-topic", groupId = "file-group")
    public void consume(String event) throws JsonProcessingException {
        ObjectMapper mapper = new ObjectMapper();
        DocumentUploadedEvent documentUploadedEvent =
                mapper.readValue(event,
                        DocumentUploadedEvent.class);
        logger.info("Received event {}", documentUploadedEvent);
        try {
            DocumentMetadata entity =
                    documentMetadataRepository
                            .findById(documentUploadedEvent.getId()).orElseThrow(() ->
                                    new NoSuchElementException("No document found with id: "
                                            + documentUploadedEvent.getId()));

            String content;
            if (entity.getContentType() != null && entity.getContentType().startsWith("image/")) {
                byte[] imageBytes = s3Client.getObjectAsBytes(GetObjectRequest.builder()
                        .bucket(bucketName)
                        .key(documentUploadedEvent.getS3Key())
                        .build()).asByteArray();
                content = llmSummarizationService.extractTextFromImage(imageBytes, entity.getContentType());
            } else {
                content = textExtractorService.extractTextFromS3(bucketName,
                        documentUploadedEvent.getS3Key());
            }

            String summary = llmSummarizationService.summarize(content);

            entity.setOriginalText(content);
            entity.setSummary(summary);
            entity.setStatus(DocumentStatus.COMPLETED);
            documentMetadataRepository.save(entity);
        } catch (Exception e) {
            DocumentMetadata entity =
                    documentMetadataRepository
                            .findById(documentUploadedEvent.getId()).orElseThrow(() ->
                                    new NoSuchElementException("No document found with id: "
                                            + documentUploadedEvent.getId()));
            entity.setStatus(DocumentStatus.FAILED);
            documentMetadataRepository.save(entity);
            logger.info("Error occurred while sending event", e);
        }
    }
}
