package com.documentai.controller;

import com.documentai.security.JwtService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AnonymousAuthController {

    private final JwtService jwtService;

    public AnonymousAuthController(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    @GetMapping("/anonymous")
    public ResponseEntity<Map<String, String>> generateAnonymousToken() {
        String token = jwtService.generateAnonymousToken();
        return ResponseEntity.ok(Map.of("token", token));
    }
}