package com.mercado.backend.measurement.repository;

import com.mercado.backend.measurement.model.MeasurementUnit;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MeasurementUnitRepository extends JpaRepository<MeasurementUnit, UUID> {}
