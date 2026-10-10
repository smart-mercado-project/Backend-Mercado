package com.mercado.backend.measurement.application;

import com.mercado.backend.common.application.InvalidOperationException;

public class UnknownUnitException extends InvalidOperationException {
  public UnknownUnitException(String code) {
    super(
        "UNKNOWN_UNIT", "Unknown unit", "No active measurement unit has the code '" + code + "'.");
  }
}
