package com.mercado.backend.auth.application;

public record ResetPasswordCommand(String token, String newPassword) {}
