package com.mercado.backend.notification.application.port;

public enum PushSendResult {
  SENT,
  /** FCM will never accept this token again (unregistered or not ours); it should be deleted. */
  INVALID_TOKEN,
  /** A temporary FCM problem: the same send may succeed later. */
  RETRY_LATER,
  /** Any other failure: retrying the same send is not expected to help. */
  FAILED
}
