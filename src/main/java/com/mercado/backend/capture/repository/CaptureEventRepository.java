package com.mercado.backend.capture.repository;

import com.mercado.backend.capture.model.CaptureEvent;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CaptureEventRepository extends JpaRepository<CaptureEvent, UUID> {}
