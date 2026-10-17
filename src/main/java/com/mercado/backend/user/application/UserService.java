package com.mercado.backend.user.application;

import com.mercado.backend.auth.model.User;
import com.mercado.backend.auth.repository.UserRepository;
import com.mercado.backend.common.model.UserName;
import com.mercado.backend.user.api.UserDtos.UserResponse;
import java.math.BigDecimal;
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
    return new UserResponse(
        user.getFullName(), user.getEmail(), user.getDefaultBudgetAmount(), user.getUpdatedAt());
  }

  @Transactional
  public UserResponse updateCurrentUser(String email, UpdateUserCommand command) {
    User user =
        users
            .findByEmail(email)
            .orElseThrow(() -> new ResourceNotFoundException("User not found for email: " + email));

    UserName name =
        command.fullName() == null
            ? new UserName(user.getFirstName(), user.getLastName())
            : UserName.fromFullName(command.fullName());

    BigDecimal budget =
        command.defaultBudgetProvided()
            ? command.defaultBudgetAmount()
            : user.getDefaultBudgetAmount();

    user.updateProfile(name, budget);

    User saved = users.save(user);

    return new UserResponse(
        saved.getFullName(),
        saved.getEmail(),
        saved.getDefaultBudgetAmount(),
        saved.getUpdatedAt());
  }
}
