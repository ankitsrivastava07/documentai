package com.documentai.controller;

import com.documentai.dto.ApiResponse;
import com.documentai.dto.DocumentDto;
import com.documentai.service.DocumentService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/v1/documents")
public class DocumentController {
    private final DocumentService documentService;

    public DocumentController(DocumentService documentService) {
        this.documentService = documentService;
    }

    @PostMapping
    public ResponseEntity<ApiResponse> createDocument(@RequestParam MultipartFile file,
                                                      HttpServletRequest request) {
        ApiResponse created = documentService
                .save(file, request);
        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(created);
    }

    @GetMapping("/{id}")
    public ResponseEntity<DocumentDto> getDocumentById(@PathVariable String id,
                                                       HttpServletRequest request) {
        DocumentDto documentDto = documentService
                .findDocumentById(id, request);
        return new ResponseEntity<>(documentDto, HttpStatus.ACCEPTED);
    }

    @GetMapping
    public ResponseEntity<List<DocumentDto>> getAllDocuments(
            @RequestParam(defaultValue = "0") int offset,
            @RequestParam(defaultValue = "10") int limit,
            HttpServletRequest request) {
        List<DocumentDto> documents = documentService.getAllDocuments(offset, limit, request);
        return ResponseEntity.ok(documents);
    }
}