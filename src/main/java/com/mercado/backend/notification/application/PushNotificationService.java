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

  public boolean hasDevices(UUID userId) {
    return !devices.findByUserId(userId).isEmpty();
  }

  /** Sends to every device of the user and deletes the tokens FCM reports as UNREGISTERED. */
  public int notifyUser(UUID userId, PushMessage message) {
    int delivered = 0;
    for (PushDevice device : devices.findByUserId(userId)) {
      PushSendResult result = sender.send(device.getToken(), message);
      switch (result) {
        case SENT -> delivered++;
        case UNREGISTERED -> devices.deleteByToken(device.getToken());
        case FAILED -> {}
      }
    }
    return delivered;
  }
}
