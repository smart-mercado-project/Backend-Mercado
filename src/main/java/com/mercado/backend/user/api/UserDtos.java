package com.mercado.backend.user.api;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;

public final class UserDtos {
  private UserDtos() {}

  @Getter
  static class UpdateRequest {
    @Size(max = 200)
    @Pattern(regexp = ".*\\S.*", message = "must not be blank when provided")
    @Schema(description = "Omit to keep the saved name.")
    private String fullName;

    @DecimalMin("0.00")
    @Digits(integer = 12, fraction = 2)
    @Schema(description = "Omit to keep the saved value; send null to clear it.")
    private BigDecimal defaultBudgetAmount;

    @JsonIgnore
    @Schema(hidden = true)
    private boolean defaultBudgetAmountProvided;

    public void setFullName(String fullName) {
      this.fullName = fullName;
    }

    public void setDefaultBudgetAmount(BigDecimal defaultBudgetAmount) {
      this.defaultBudgetAmount = defaultBudgetAmount;
      this.defaultBudgetAmountProvided = true;
    }
  }

  @JsonInclude(JsonInclude.Include.NON_NULL)
  @Schema(
      name = "UserResponse",
      description = "Response containing the current user's profile data.")
  public record UserResponse(
      @Schema(description = "User's full name.", example = "Developer User") String fullName,
      @Schema(description = "User's email address.", example = "developer@example.test")
          String email,
      @Schema(
              description = "Default budget for new shopping sessions, as a decimal string.",
              example = "200.50")
          String defaultBudgetAmount,
      @Schema(description = "User's profile updated at.") Instant updatedAt) {}
}
