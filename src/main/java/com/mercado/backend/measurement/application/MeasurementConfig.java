package com.mercado.backend.measurement.application;

import com.mercado.backend.measurement.model.MeasurementDimension;
import com.mercado.backend.measurement.repository.MeasurementDimensionRepository;
import com.mercado.backend.measurement.repository.MeasurementUnitRepository;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
class MeasurementConfig {
  @Bean
  MeasurementUnitCatalog measurementUnitCatalog(
      MeasurementUnitRepository units, MeasurementDimensionRepository dimensions) {
    return new MeasurementUnitCatalog(
        () -> {
          Map<UUID, String> dimensionCodes =
              dimensions.findAll().stream()
                  .collect(
                      Collectors.toMap(MeasurementDimension::getId, MeasurementDimension::getCode));
          return units.findAll().stream()
              .map(
                  unit ->
                      new Unit(
                          unit.getId(),
                          unit.getCode(),
                          unit.getSymbol(),
                          dimensionCodes.get(unit.getDimensionId()),
                          unit.getFactorToBase(),
                          unit.isActive()))
              .toList();
        });
  }
}
