package com.documentai.service;

import com.documentai.dto.ApiResponse;
import com.documentai.dto.AuthDtos;
import com.documentai.entity.Role;
import com.documentai.entity.User;
import com.documentai.repository.UserRepository;
import com.documentai.security.JwtService;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.Map;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final UserDetailsService userDetailsService;
    private final JwtService jwtService;

    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            AuthenticationManager authenticationManager,
            UserDetailsService userDetailsService,
            JwtService jwtService
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.userDetailsService = userDetailsService;
        this.jwtService = jwtService;
    }

    public AuthDtos.AuthResponse register(AuthDtos.RegisterRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase();
        String normalizedUsername = request.username().trim();

        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new IllegalArgumentException("Email is already taken");
        }
        if (userRepository.existsByUsername(normalizedUsername)) {
            throw new IllegalArgumentException("Username is already taken");
        }

        User user = new User();
        user.setName(request.name());
        user.setUsername(normalizedUsername);
        user.setEmail(normalizedEmail);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setRole(Role.valueOf("USER")); // Always assign default role server-side
        user.setEnabled(true);

        User saved = userRepository.save(user);

        UserDetails userDetails = userDetailsService.loadUserByUsername(saved.getUsername());
        String token = jwtService.generateToken(
                Map.of("role", saved.getRole(), "userId", saved.getId()),
                userDetails
        );

        return new AuthDtos.AuthResponse(
                token,
                "Bearer",
                saved.getId(),
                saved.getUsername(),
                saved.getEmail(),
                saved.getRole().name()
        );
    }

    public ApiResponse login(AuthDtos.LoginRequest request) {
        String identifier = request.email().trim();

        try {
            authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(identifier, request.password())
            );

            User user = userRepository.findByEmailOrUsername(identifier.toLowerCase(), identifier)
                    .orElseThrow(() -> new IllegalArgumentException("Invalid credentials"));

            UserDetails userDetails = userDetailsService.loadUserByUsername(user.getUsername());
            String token = jwtService.generateToken(
                    Map.of("role", user.getRole(), "userId", user.getId()),
                    userDetails
            );

            ApiResponse apiResponse = new ApiResponse();
            apiResponse.setData(new AuthDtos.AuthResponse(
                    token,
                    "Bearer",
                    user.getId(),
                    user.getUsername(),
                    user.getEmail(),
                    user.getRole().name()
            ));

            apiResponse.setMessage("Logged in successfully");
            apiResponse.setSuccess(Boolean.TRUE);
            return apiResponse;
        } catch (BadCredentialsException e) {

            ApiResponse apiResponse = new ApiResponse();
            apiResponse.setMessage("Invalid username/email or password");
            apiResponse.setSuccess(Boolean.FALSE);
            return apiResponse;
        }
    }
}