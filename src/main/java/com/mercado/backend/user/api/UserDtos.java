package com.mercado.backend.user.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public final class UserDtos {
  private UserDtos() {}

  @Schema (name = "UpdateRequest", description = "Data for updating the current user's profile.")
  public record UpdateRequest(
      @Schema(description = "User's first name.", example = "Ana")
          @Size(min = 1, max = 50)
          String firstName,
      @Schema(description = "User's last name.", example = "García")
          @Size(min = 1, max = 50)
          String lastName,
      @Schema(description = "User's email address.", example = "ana.garcia@example.com")
          @Email
          @Size(max = 254)
          String email) {}

   public record UserResponse(
      @Schema(description = "Unique identifier for the user.")
          UUID id,
      @Schema(description = "User's first name.")
          String firstName,
      @Schema(description = "User's last name.")
          String lastName,
      @Schema(description = "User's email address.")
          String email) {}

}
