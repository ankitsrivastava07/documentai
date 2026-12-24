
package com.documentai.dto;

import com.documentai.entity.DocumentStatus;

import java.time.Instant;
import java.util.List;

public class DocumentDto {

    private String id;
    private String title;
    private String originalText;
    private String summary;
    private List<String> keyPoints;
    private Instant createdAt;
    private DocumentStatus status;

    public DocumentDto() {
    }

    public DocumentDto(
            String id,
            String title,
            String originalText,
            String summary,
            Instant createdAt) {
        this.id = id;
        this.title = title;
        this.originalText = originalText;
        this.summary = summary;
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

    public String getOriginalText() {
        return originalText;
    }

    public void setOriginalText(String originalText) {
        this.originalText = originalText;
    }

    public String getSummary() {
        return summary;
    }

    public void setSummary(String summary) {
        this.summary = summary;
    }

    public List<String> getKeyPoints() {
        return keyPoints;
    }

    public void setKeyPoints(List<String> keyPoints) {
        this.keyPoints = keyPoints;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public DocumentStatus getStatus() {
        return status;
    }

    public void setStatus(DocumentStatus status) {
        this.status = status;
    }
}
