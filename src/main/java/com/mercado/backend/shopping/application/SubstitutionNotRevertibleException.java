package com.mercado.backend.shopping.application;

import com.mercado.backend.common.application.ResourceConflictException;

public class SubstitutionNotRevertibleException extends ResourceConflictException {
  public SubstitutionNotRevertibleException() {
    super(
        "SUBSTITUTION_NOT_REVERTIBLE",
        "Substitution cannot be reverted",
        "Only an applied substitution whose replacement is still in the cart can be reverted.");
  }
}
