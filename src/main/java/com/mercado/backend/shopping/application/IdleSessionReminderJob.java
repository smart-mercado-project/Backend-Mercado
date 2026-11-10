package com.mercado.backend.shopping.application;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.push.provider", havingValue = "firebase")
class IdleSessionReminderJob {
  private final IdleSessionReminderService reminders;

  @Scheduled(
      fixedDelayString = "${app.push.idle-reminder.check-interval:PT10M}",
      initialDelayString = "PT1M")
  void run() {
    reminders.sendDueReminders();
  }
}
