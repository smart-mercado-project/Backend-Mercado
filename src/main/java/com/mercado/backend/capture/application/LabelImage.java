package com.mercado.backend.capture.application;

/** The crop of the label the device sent; it lives only for the duration of one request. */
public record LabelImage(String mediaType, byte[] data) {}
