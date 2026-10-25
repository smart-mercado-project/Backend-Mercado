package com.mercado.backend.flows;

import static org.assertj.core.api.Assertions.assertThat;

import com.mercado.backend.support.IntegrationTestSupport;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class MeasurementUnitsFlowTest extends IntegrationTestSupport {
  @Test
  void listsSeededUnitsByCode() {
    Json units = get("/api/measurement-units", registerUser());

    assertThat(units.status()).isEqualTo(HttpStatus.OK);
    assertThat(units.list("items"))
        .contains(
            (Object) Map.of("code", "G", "symbol", "g", "dimension", "MASS"),
            Map.of("code", "KG", "symbol", "kg", "dimension", "MASS"),
            Map.of("code", "PACKAGE", "symbol", "pacote", "dimension", "PACKAGE_COUNT"));
  }

  @Test
  void requiresAuthentication() {
    assertThat(get("/api/measurement-units", null).status()).isEqualTo(HttpStatus.UNAUTHORIZED);
  }
}
