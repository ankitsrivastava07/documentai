package com.documentai.dto;

public class DocumentUploadedEvent {

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getS3Key() {
        return s3Key;
    }

    public void setS3Key(String s3Key) {
        this.s3Key = s3Key;
    }

    private String id;
    private String s3Key;
}
