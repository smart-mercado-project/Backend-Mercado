package com.mercado.backend.notification.application;

import com.mercado.backend.common.application.ResourceNotFoundException;
import com.mercado.backend.notification.model.PushDevice;
import com.mercado.backend.notification.model.PushPlatform;
import com.mercado.backend.notification.repository.PushDeviceRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class PushDeviceService {
  private final PushDeviceRepository devices;
  private final Clock clock;

  /** Registers a token, or refreshes it (moving it to this user if another account had it). */
  @Transactional
  public void register(UUID userId, String token, PushPlatform platform) {
    Instant now = clock.instant();
    devices
        .findByToken(token)
        .ifPresentOrElse(
            device -> device.refresh(userId, platform, now),
            () -> devices.save(new PushDevice(userId, token, platform, now)));
  }

  /** Only the owner can remove a token; anyone else gets the same 404 as for an unknown one. */
  @Transactional
  public void remove(UUID userId, String token) {
    PushDevice device =
        devices
            .findByTokenAndUserId(token, userId)
            .orElseThrow(
                () ->
                    new ResourceNotFoundException(
                        "PUSH_DEVICE_NOT_FOUND",
                        "Push device not found",
                        "No push device is registered with this token."));
    devices.delete(device);
  }

  @Transactional
  public void removeAllForUser(UUID userId) {
    devices.deleteAllByUserId(userId);
  }
}
