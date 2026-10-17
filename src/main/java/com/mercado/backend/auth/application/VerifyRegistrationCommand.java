package com.mercado.backend.auth.application;

public record VerifyRegistrationCommand(String email, String code) {}
