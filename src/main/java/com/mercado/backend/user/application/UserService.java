package com.mercado.backend.user.application;

import com.mercado.backend.auth.model.User;
import com.mercado.backend.auth.repository.UserRepository;
import com.mercado.backend.common.model.UserName;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {
  private final UserRepository users;
  private final Clock clock;

  public UserService(UserRepository users, Clock clock) {
    this.users = users;
    this.clock = clock;
  }

  @Transactional(readOnly = true)
  public UserProfileView getCurrentUser(UUID userId) {
    return view(find(userId));
  }

  @Transactional
  public UserProfileView updateCurrentUser(UUID userId, UpdateUserCommand command) {
    User user = find(userId);
    UserName name =
        command.fullName() == null
            ? new UserName(user.getFirstName(), user.getLastName())
            : UserName.fromFullName(command.fullName());
    BigDecimal budget =
        command.defaultBudgetProvided()
            ? command.defaultBudgetAmount()
            : user.getDefaultBudgetAmount();
    user.updateProfile(name, budget, Instant.now(clock));
    return view(users.save(user));
  }

  /** Locks the user's row until the caller's transaction ends. */
  @Transactional
  public void lock(UUID userId) {
    users.lockById(userId).orElseThrow(UserNotFoundException::new);
  }

  private User find(UUID userId) {
    return users.findById(userId).orElseThrow(UserNotFoundException::new);
  }

  private static UserProfileView view(User user) {
    return new UserProfileView(
        user.getFullName(), user.getEmail(), user.getDefaultBudgetAmount(), user.getUpdatedAt());
  }
}
