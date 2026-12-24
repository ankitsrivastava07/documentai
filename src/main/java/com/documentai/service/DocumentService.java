package com.documentai.service;

import com.documentai.dto.ApiResponse;
import com.documentai.dto.DocumentDto;
import com.documentai.entity.DocumentMetadata;
import com.documentai.entity.DocumentStatus;
import com.documentai.exception.exp.DocumentNotFoundException;
import com.documentai.repository.DocumentMetadataRepository;
import com.documentai.security.JwtService;
import com.documentai.validation.FileValidationService;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.SendMessageRequest;

import java.io.InputStream;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class DocumentService {
    private static final Logger log = LoggerFactory.getLogger(DocumentService.class);

    private final S3Client s3Client;
    private final DocumentMetadataRepository metadataRepository;
    private final JwtService jwtService;
    private final FileValidationService fileValidationService;
    private final SqsClient sqsClient;

    @Value("${aws.s3.bucket}")
    private String bucketName;
    @Value("${aws.sqs.queue-url}")
    private String queueUrl;

    public DocumentService(S3Client s3Client,
                           DocumentMetadataRepository metadataRepository,
                           JwtService jwtService,
                           FileValidationService fileValidationService,
                           SqsClient sqsClient) {
        this.s3Client = s3Client;
        this.metadataRepository = metadataRepository;
        this.jwtService = jwtService;
        this.fileValidationService = fileValidationService;
        this.sqsClient = sqsClient;
    }

    /**
     * 1. Upload lifecycle: stores initial metadata in MongoDB, uploads file to S3,
     * and marks status as UPLOADED (awaiting S3 event notification).
     */

    public ApiResponse save(MultipartFile file, HttpServletRequest request) {

        log.info("save file");

        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Uploaded file must not be empty");
        }

        fileValidationService.validateFile(file);

        String authHeader = request.getHeader("Authorization");

        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            throw new IllegalArgumentException("Valid Bearer token is required");
        }

        String token = authHeader.substring(7);

        String id;

        if (jwtService.isAnonymousToken(token)) {
            id = jwtService.extractUsername(token);
            log.info("Processing document for anonymous visitor");
        } else {
            id = jwtService.extractClaim(token, claims ->
                    claims.get("userId", String.class));

            if (id == null || id.isBlank()) {
                id = jwtService.extractUsername(token);
            }

            log.info("Processing document for registered user");
        }

        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("Token identity is missing");
        }

        String documentId = UUID.randomUUID().toString();

        String safeFileName = file.getOriginalFilename();

        if (safeFileName == null || safeFileName.isBlank()) {
            safeFileName = "document-" + documentId;
        }

        safeFileName = safeFileName.replaceAll("[^a-zA-Z0-9._-]", "_");

        String s3Key = "user/" + id + "/" + documentId + "/" + safeFileName;

        Instant now = Instant.now();

        log.info("Original File size is {}", file.getSize());
        log.info("Uploading File to S3 key {}", s3Key);

        DocumentMetadata metadata = new DocumentMetadata();

        metadata.setId(documentId);
        metadata.setFileName(safeFileName);
        metadata.setContentType(file.getContentType());
        metadata.setSizeBytes(file.getSize());
        metadata.setS3Bucket(bucketName);
        metadata.setS3Key(s3Key);
        metadata.setUploadedBy(id);
        metadata.setStatus(DocumentStatus.PENDING);
        metadata.setCreatedAt(now);
        metadata.setUpdatedAt(now);

        metadata = metadataRepository.save(metadata);

        try (InputStream inputStream = file.getInputStream()) {
            PutObjectRequest putRequest = PutObjectRequest.builder()
                    .bucket(bucketName)
                    .key(s3Key)
                    .contentType(file.getContentType())
                    .build();

            s3Client.putObject(
                    putRequest,
                    RequestBody.fromInputStream(inputStream, file.getSize())
            );

            metadata.setStatus(DocumentStatus.PENDING);
            metadata.setUpdatedAt(Instant.now());

            metadata = metadataRepository.save(metadata);


            String queueMessage = "{\"documentId\":\"" + documentId + "\"}";

            sqsClient.sendMessage(SendMessageRequest.builder()
                    .queueUrl(queueUrl)
                    .messageGroupId("document-processing")
                    .messageDeduplicationId(documentId)
                    .messageBody(queueMessage)
                    .build());

            log.info("Queued document {} for asynchronous processing in SQS", documentId);
            ApiResponse apiResponse = new ApiResponse();
            apiResponse.setMessage("Successfully uploaded file");
            apiResponse.setSuccess(Boolean.TRUE);
            apiResponse.setData(metadata);

            return apiResponse;

        } catch (Exception ex) {

            log.error("Failed to upload document {} to S3", documentId, ex);

            metadata.setStatus(DocumentStatus.FAILED);
            metadata.setErrorMessage("Document processing failed");
            metadata.setUpdatedAt(Instant.now());

            metadataRepository.save(metadata);

            ApiResponse apiResponse = new ApiResponse();

            apiResponse.setMessage("Document upload failed");
            apiResponse.setSuccess(Boolean.FALSE);

            return apiResponse;
        }
    }

    public DocumentDto findDocumentById(String id, HttpServletRequest request) {
        String ownerId = resolveOwnerId(request);
        DocumentDto documentDto = new DocumentDto();
        DocumentMetadata documentMetadata = metadataRepository
                .findByIdAndUploadedBy(id, ownerId)
                .orElseThrow(() ->
                        new DocumentNotFoundException("Document not found"));

        documentDto.setOriginalText(documentMetadata.getOriginalText());
        documentDto.setKeyPoints(documentMetadata.getKeyPoints());
        documentDto.setId(documentMetadata.getId());
        documentDto.setStatus(documentMetadata.getStatus());
        documentDto.setSummary(documentMetadata.getSummary());
        documentDto.setTitle(documentMetadata.getTitle());
        documentDto.setCreatedAt(documentMetadata.getCreatedAt());
        return documentDto;
    }

    public List<DocumentDto> getAllDocuments(
            int offset,
            int limit,
            HttpServletRequest request) {

        if (limit < 1 || limit > 100 || offset < 0) {
            throw new IllegalArgumentException(
                    "offset must be non-negative and limit must be between 1 and 100");
        }

        String ownerId = resolveOwnerId(request);

        return metadataRepository.findByUploadedByOrderByCreatedAtDesc(ownerId)
                .stream()
                .skip(offset)
                .limit(limit)
                .map(e -> {
                    DocumentDto documentDto = new DocumentDto();

                    documentDto.setId(e.getId());
                    documentDto.setSummary(e.getSummary());

                    String title = e.getTitle();
                    String documentTitle = (title == null || title.isBlank())
                            ? e.getFileName()
                            : title;

                    documentDto.setTitle(documentTitle);
                    documentDto.setCreatedAt(e.getCreatedAt());

                    return documentDto;
                })
                .toList();
    }


    private String resolveOwnerId(HttpServletRequest request) {
        String authHeader = request.getHeader("Authorization");
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            throw new IllegalArgumentException("Valid Bearer token is required");
        }

        String token = authHeader.substring(7);
        if (jwtService.isAnonymousToken(token)) {
            String anonymousId = jwtService.extractUsername(token);
            if (anonymousId == null || anonymousId.isBlank()) {
                throw new IllegalArgumentException("Token identity is missing");
            }
            return anonymousId;
        }

        String userId = jwtService.extractClaim(token, claims ->
                claims.get("userId", String.class));
        if (userId == null || userId.isBlank()) {
            userId = jwtService.extractUsername(token);
        }
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("Token identity is missing");
        }
        return userId;
    }
}
