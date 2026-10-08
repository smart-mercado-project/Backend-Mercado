package com.mercado.backend.auth.application;

import java.time.Instant;

public record IssuedAuthentication(
    String accessToken, String refreshToken, Instant sessionExpiresAt) {}
