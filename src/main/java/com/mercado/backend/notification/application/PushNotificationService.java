package com.mercado.backend.notification.application;

import com.mercado.backend.notification.application.port.PushMessage;
import com.mercado.backend.notification.application.port.PushNotificationSender;
import com.mercado.backend.notification.application.port.PushSendResult;
import com.mercado.backend.notification.model.PushDevice;
import com.mercado.backend.notification.repository.PushDeviceRepository;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class PushNotificationService {
  private final PushDeviceRepository devices;
  private final PushNotificationSender sender;

  /** How many devices got the message, and whether a failed send may succeed if tried later. */
  public record Delivery(int delivered, boolean retryLater) {}

  /** Sends to every device of the user and deletes the tokens FCM will never accept again. */
  public Delivery notifyUser(UUID userId, PushMessage message) {
    int delivered = 0;
    boolean retryLater = false;
    for (PushDevice device : devices.findByUserId(userId)) {
      PushSendResult result = sender.send(device.getToken(), message);
      switch (result) {
        case SENT -> delivered++;
        case INVALID_TOKEN -> devices.deleteByToken(device.getToken());
        case RETRY_LATER -> retryLater = true;
        case FAILED -> {}
      }
    }
    return new Delivery(delivered, retryLater);
  }
}
