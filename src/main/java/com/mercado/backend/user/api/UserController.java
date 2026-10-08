package com.example.backend.user.api;

import com.example.backend.user.api.UserDtos.RegisterRequest;
import com.example.backend.user.api.UserDtos.RegisterResponse;
import com.example.backend.user.application.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
@Tag(name = "User", description = "User management endpoints")
public class UserController {
    private final UserService userService;
    private final UserApiMapper mapper;

    @PostMapping("/register")
    @Operation(
        summary = "Register",
        description = "Creates a new user account. The JSON response contains the user's ID and other details.")
    public ResponseEntity<RegisterResponse> register(@Valid @RequestBody RegisterRequest request) {
        return issueResponse(userService.register(mapper.toCommand(request)), HttpStatus.CREATED);
    }

    private ResponseEntity<RegisterResponse> issueResponse(RegisterResponse response, HttpStatus status) {
        return ResponseEntity.status(status)
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header(HttpHeaders.PRAGMA, "no-cache")
                .body(response);
    }
}