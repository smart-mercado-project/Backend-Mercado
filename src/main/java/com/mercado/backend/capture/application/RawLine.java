package com.mercado.backend.capture.application;

/** One line as the device's OCR returned it, with its box in image pixels. */
public record RawLine(String text, int left, int top, int width, int height) {}
