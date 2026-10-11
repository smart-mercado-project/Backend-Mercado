package com.mercado.backend.user.application;

public record UpdateUserCommand(
    String firstName,
    String lastName,
    String email
) {
}
