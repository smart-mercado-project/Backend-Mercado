package com.mercado.backend.measurement.application;

import com.mercado.backend.common.application.InvalidOperationException;

public class IncompatibleUnitsException extends InvalidOperationException {
  public IncompatibleUnitsException(Unit from, Unit to) {
    super(
        "INCOMPATIBLE_UNITS",
        "Incompatible units",
        "Units "
            + from.code()
            + " ("
            + from.dimension()
            + ") and "
            + to.code()
            + " ("
            + to.dimension()
            + ") cannot be converted into each other.");
  }
}
