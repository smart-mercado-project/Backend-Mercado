package com.mercado.backend.auth.application;

public record RegisterUserCommand(
    String firstName, String lastName, String email, String password) {}
