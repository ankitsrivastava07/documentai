package com.documentai.dto;

import java.time.Instant;

public class DocumentMetadataDto {

    private String id;
    private String title;
    private Instant createdAt;

    public DocumentMetadataDto() {
    }

    public DocumentMetadataDto(String id, String title, Instant createdAt) {
        this.id = id;
        this.title = title;
        this.createdAt = createdAt;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}