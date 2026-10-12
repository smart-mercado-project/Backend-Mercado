package com.mercado.backend.user.application;

import com.mercado.backend.auth.model.User;
import com.mercado.backend.auth.repository.UserRepository;
import com.mercado.backend.user.api.UserDtos.UserResponse;
import java.util.Objects;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {
  private final UserRepository users;

  public UserService(UserRepository users, PasswordEncoder passwordEncoder) {
    this.users = users;
  }

  @Transactional(readOnly = true)
  public UserResponse getCurrentUser(String email) {
    User user =
        users
            .findByEmail(email)
            .orElseThrow(() -> new ResourceNotFoundException("User not found for email: " + email));
    return new UserResponse(user.getId(), user.getFirstName(), user.getLastName(), user.getEmail());
  }

  @Transactional
  public UserResponse updateCurrentUser(String email, UpdateUserCommand request) {
    User user =
        users
            .findByEmail(email)
            .orElseThrow(() -> new ResourceNotFoundException("User not found for email: " + email));

    String firstName = Objects.requireNonNullElse(request.firstName(), user.getFirstName());
    String lastName = Objects.requireNonNullElse(request.lastName(), user.getLastName());

    String newEmail =
        User.normalizeEmail(Objects.requireNonNullElse(request.email(), user.getEmail()));
    if (!newEmail.equalsIgnoreCase(user.getEmail()) && users.existsByEmail(newEmail)) {
      throw new EmailAlreadyExistsException(newEmail);
    }

    user.setFirstName(firstName);
    user.setLastName(lastName);
    user.setEmail(newEmail);

    User saved = users.save(user);

    return new UserResponse(
        saved.getId(), saved.getFirstName(), saved.getLastName(), saved.getEmail());
  }
}
