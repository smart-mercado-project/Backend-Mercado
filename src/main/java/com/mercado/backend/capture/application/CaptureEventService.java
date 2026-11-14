package com.mercado.backend.capture.application;

import com.mercado.backend.capture.model.CaptureEvent;
import com.mercado.backend.capture.repository.CaptureEventRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Records how the produce model did on a photo, without anything that identifies the shopper. */
@Service
@RequiredArgsConstructor
public class CaptureEventService {
  private final CaptureEventRepository events;
  private final Clock clock;

  /** Joins the caller's transaction, so an event exists only for a line that was saved. */
  @Transactional
  public void record(CaptureFeedback feedback, UUID chosenProduceItemId) {
    events.save(
        CaptureEvent.record(
            feedback.modelVersion(),
            feedback.suggestedLabel(),
            feedback.confidence(),
            chosenProduceItemId,
            LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC)));
  }
}
