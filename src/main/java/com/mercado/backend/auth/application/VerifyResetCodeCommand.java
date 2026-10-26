package com.mercado.backend.auth.application;

public record VerifyResetCodeCommand(String email, String code) {}
