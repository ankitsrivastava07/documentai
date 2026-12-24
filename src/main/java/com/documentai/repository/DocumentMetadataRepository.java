package com.documentai.repository;

import com.documentai.entity.DocumentMetadata;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface DocumentMetadataRepository extends MongoRepository<DocumentMetadata, String> {

    List<DocumentMetadata> findByTitleContainingIgnoreCase(String title);

    Optional<DocumentMetadata> findFirstByTitleOrderByCreatedAtDesc(String title);

    Optional<DocumentMetadata> findByIdAndUploadedBy(String id, String uploadedBy);

    List<DocumentMetadata> findByUploadedByOrderByCreatedAtDesc(String uploadedBy);

}
