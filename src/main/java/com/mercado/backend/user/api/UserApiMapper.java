package com.mercado.backend.user.api;

import com.mercado.backend.common.api.Decimals;
import com.mercado.backend.user.application.UpdateUserCommand;
import com.mercado.backend.user.application.UserProfileView;
import org.springframework.stereotype.Component;

@Component
public class UserApiMapper {
  public UpdateUserCommand toCommand(UserDtos.UpdateRequest request) {
    return new UpdateUserCommand(
        request.getFullName(),
        request.isDefaultBudgetAmountProvided(),
        request.getDefaultBudgetAmount());
  }

  public UserDtos.UserResponse toResponse(UserProfileView view) {
    return new UserDtos.UserResponse(
        view.fullName(),
        view.email(),
        Decimals.money(view.defaultBudgetAmount()),
        view.updatedAt());
  }
}
