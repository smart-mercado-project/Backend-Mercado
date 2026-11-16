package com.mercado.backend.capture.application;

import java.math.BigDecimal;

/**
 * What the on-device produce model answered for the photo behind a cart line: its version, its top
 * label and that label's probability.
 */
public record CaptureFeedback(String modelVersion, String suggestedLabel, BigDecimal confidence) {}
