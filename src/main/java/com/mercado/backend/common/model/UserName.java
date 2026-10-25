package com.mercado.backend.common.model;

public record UserName(String firstName, String lastName) {
  public static UserName fromFullName(String fullName) {
    String normalized = fullName.trim().replaceAll("\\s+", " ");
    int space = normalized.indexOf(' ');
    if (space < 0) {
      return new UserName(normalized, "");
    }
    return new UserName(normalized.substring(0, space), normalized.substring(space + 1));
  }
}
