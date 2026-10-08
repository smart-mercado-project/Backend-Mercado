package com.example.backend.user.api;

import org.springframework.stereotype.Component;

@Component
public class UserApiMapper {
    public RegisterCommand toCommand(UserDtos.RegisterRequest request) {
        return new RegisterCommand(
            request.firstName(),
            request.lastName(),
            request.username(),
            request.email(),
            request.password()
        );
    }
}