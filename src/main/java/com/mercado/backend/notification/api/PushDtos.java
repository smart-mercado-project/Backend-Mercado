package com.mercado.backend.notification.api;

import com.mercado.backend.notification.model.PushPlatform;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class PushDtos {
  private PushDtos() {}

  public record RegisterDeviceRequest(
      @Schema(description = "FCM registration token of the device.") @NotBlank @Size(max = 512)
          String token,
      @Schema(description = "Device platform. Only ANDROID is supported.", example = "ANDROID")
          @NotNull
          PushPlatform platform) {}
}
