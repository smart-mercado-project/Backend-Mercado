package com.mercado.backend.capture.application;

/**
 * A line after normalization. {@code raw} keeps the OCR text (accents included) for display; {@code
 * text} is uppercase, accent-free, whitespace-collapsed and has OCR letter confusions fixed inside
 * numbers. {@code relHeight} is the line height relative to the tallest line: the larger the print,
 * the closer to 1.
 */
public record TextLine(
    int index,
    String raw,
    String text,
    int left,
    int top,
    int width,
    int height,
    double relHeight) {

  public double centerY() {
    return top + height / 2.0;
  }

  public int right() {
    return left + width;
  }
}
