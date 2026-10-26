package com.mercado.backend.auth.application;

public record ResetPasswordCommand(String email, String code, String newPassword) {}
