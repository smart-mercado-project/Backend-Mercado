package com.mercado.backend.shopping.application;

import com.mercado.backend.common.application.ResourceNotFoundException;

public class SubstitutionNotFoundException extends ResourceNotFoundException {
  public SubstitutionNotFoundException() {
    super(
        "SUBSTITUTION_NOT_FOUND",
        "Substitution not found",
        "No substitution with this identifier exists in the shopping session.");
  }
}
