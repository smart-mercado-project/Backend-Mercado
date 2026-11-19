package com.mercado.backend.shopping.application;

/**
 * The session answered by a request that may create something. {@code created} is false when the
 * client repeated an ID it had already used, so nothing changed.
 */
public record ShoppingSessionWrite(ShoppingSessionView session, boolean created) {}
