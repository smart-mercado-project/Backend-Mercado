package com.mercado.backend.shopping.application;

import com.mercado.backend.common.application.ResourceConflictException;

/** A client-chosen ID that already identifies a resource the request cannot replay. */
public class ClientIdConflictException extends ResourceConflictException {
  public ClientIdConflictException() {
    super(
        "CLIENT_ID_CONFLICT",
        "Client ID already used",
        "This ID already identifies another resource. Generate a new ID.");
  }
}
