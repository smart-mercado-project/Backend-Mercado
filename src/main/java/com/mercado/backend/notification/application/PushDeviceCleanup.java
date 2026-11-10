package com.mercado.backend.notification.application;

import com.mercado.backend.common.application.AllSessionsRevokedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class PushDeviceCleanup {
  private final PushDeviceService devices;

  @EventListener
  void onAllSessionsRevoked(AllSessionsRevokedEvent event) {
    devices.removeAllForUser(event.userId());
  }
}
