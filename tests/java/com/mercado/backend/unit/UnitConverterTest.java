package com.mercado.backend.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.mercado.backend.measurement.application.IncompatibleUnitsException;
import com.mercado.backend.measurement.application.UnitConverter;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class UnitConverterTest {
  @Test
  void convertsWithinTheSameDimension() {
    assertThat(UnitConverter.convert(new BigDecimal("0.75"), Units.KG, Units.G))
        .isEqualByComparingTo("750");
    assertThat(UnitConverter.convert(new BigDecimal("500"), Units.G, Units.KG))
        .isEqualByComparingTo("0.5");
    assertThat(UnitConverter.convert(new BigDecimal("2000"), Units.ML, Units.L))
        .isEqualByComparingTo("2");
    assertThat(UnitConverter.convert(new BigDecimal("3"), Units.PACKAGE, Units.PACKAGE))
        .isEqualByComparingTo("3");
  }

  @Test
  void neverConvertsMassToVolumeOrPackagesToUnits() {
    assertThatThrownBy(() -> UnitConverter.convert(BigDecimal.ONE, Units.KG, Units.L))
        .isInstanceOf(IncompatibleUnitsException.class);
    assertThatThrownBy(() -> UnitConverter.convert(BigDecimal.ONE, Units.PACKAGE, Units.UNIT))
        .isInstanceOf(IncompatibleUnitsException.class)
        .hasMessageContaining("PACKAGE");
  }
}
