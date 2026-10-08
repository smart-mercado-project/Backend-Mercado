package com.example.backend.user.application;

import com.example.backend.user.model.User;
import com.example.backend.user.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class UserService {
    private static final Logger log = LoggerFactory.getLogger(UserService.class);
    private final UserRepository userRepository;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    public UserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    public com.example.backend.user.api.UserDtos.RegisterResponse register(RegisterCommand command) {
        // Check for existing email
        if (userRepository.existsByEmail(command.email())) {
            log.warn("Attempt to register with existing email: {}", command.email());
            throw new com.example.backend.user.application.EmailAlreadyExistsException(command.email());
        }
        // Check for existing username
        if (userRepository.existsByUsername(command.username())) {
            log.warn("Attempt to register with existing username: {}", command.username());
            throw new com.example.backend.user.application.UsernameAlreadyExistsException(command.username());
        }

        // Enode password
        String encodedPassword = passwordEncoder.encode(command.password());

        // Create and save user
        User user = new User(
                command.firstName(),
                command.lastName(),
                command.username(),
                command.email(),
                encodedPassword
        );
        User saved = userRepository.save(user);

        // Map to response DTO
        return new com.example.backend.user.api.UserDtos.RegisterResponse(
                saved.getId(),
                saved.getFirstName(),
                saved.getLastName(),
                saved.getUsername(),
                saved.getEmail()
        );
    }
}