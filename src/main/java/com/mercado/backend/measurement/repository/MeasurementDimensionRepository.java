package com.mercado.backend.measurement.repository;

import com.mercado.backend.measurement.model.MeasurementDimension;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MeasurementDimensionRepository extends JpaRepository<MeasurementDimension, UUID> {}
