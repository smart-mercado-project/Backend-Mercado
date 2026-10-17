package com.mercado.backend.user.api;

import com.mercado.backend.user.application.UpdateUserCommand;
import org.springframework.stereotype.Component;

@Component
public class UserApiMapper {
  public UpdateUserCommand toCommand(UserDtos.UpdateRequest request) {
    return new UpdateUserCommand(
        request.getFullName(),
        request.isDefaultBudgetAmountProvided(),
        request.getDefaultBudgetAmount());
  }
}
