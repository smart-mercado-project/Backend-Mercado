package com.example.backend.auth.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Cobre AC01–AC06 da issue #7 (registro de usuário), em cima do endpoint real {@code POST
 * /api/authentication/register}.
 *
 * <p>Segue o mesmo padrão de {@link com.example.backend.ApiIntegrationTest} já existente no
 * projeto: Testcontainers com Postgres real (não H2/mocks) + {@link TestRestTemplate}.
 *
 * <p><b>Nota de verificação:</b> este arquivo foi escrito lendo o código-fonte real do projeto
 * (AuthController, AuthService, AuthDtos, Account, ApiExceptionHandler), então os nomes de
 * endpoint, DTOs e códigos de erro abaixo são exatos — mas o ambiente onde este arquivo foi escrito
 * não tem Docker disponível para subir o Testcontainers, então ele NÃO foi compilado nem executado
 * de fato. Rode {@code ./gradlew test --tests RegisterAcceptanceTest} localmente antes de confiar
 * nele.
 */
@Testcontainers
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "app.security.jwt.secret=VGhpcy10ZXN0LW9ubHktc2VjcmV0LWtleS0zMi1ieXRlcw==",
      "app.security.jwt.issuer=http://localhost:8080",
      "app.security.jwt.audience=backend-api",
      "app.security.jwt.access-token-ttl=900"
    })
@AutoConfigureTestRestTemplate
class RegisterAcceptanceTest {

  @Container @ServiceConnection
  static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:18");

  @LocalServerPort int port;

  @Autowired TestRestTemplate http;

  private static final String REGISTER_URL = "/api/authentication/register";
  // Regra real validada em AuthDtos.RegisterRequest: @Size(min = 12, max = 72).
  // A issue #7 menciona "7 e 8 caracteres" como casos extremos, mas o mínimo real
  // do projeto é 12 — os testes abaixo usam o limite real (11 rejeitado / 12 aceito).
  private static final String VALID_PASSWORD = "correct-horse-battery";

  private String uniqueEmail() {
    return "ac-test-" + System.nanoTime() + "@example.test";
  }

  // -------------------------------------------------------------------
  // AC01 — Cadastro com dados válidos cria a conta, confirma e autentica
  // -------------------------------------------------------------------
  @Test
  void ac01_registersSuccessfullyAndReturnsAccessAndRefreshTokens() {
    ResponseEntity<Map> response =
        http.postForEntity(
            url(REGISTER_URL),
            Map.of("email", uniqueEmail(), "password", VALID_PASSWORD),
            Map.class);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    assertThat(response.getBody()).containsKeys("accessToken", "refreshToken");
    assertThat((String) response.getBody().get("accessToken")).isNotBlank();
  }

  // -------------------------------------------------------------------
  // AC02 — Formato de e-mail inválido é rejeitado
  // -------------------------------------------------------------------
  @Test
  void ac02_rejectsInvalidEmailFormats() {
    for (String invalidEmail :
        new String[] {"usuario", "usuario@", "@example.test", "usuario@example", ""}) {
      ResponseEntity<Map> response =
          http.postForEntity(
              url(REGISTER_URL),
              Map.of("email", invalidEmail, "password", VALID_PASSWORD),
              Map.class);

      assertThat(response.getStatusCode())
          .as("email '%s' deveria ser rejeitado", invalidEmail)
          .isEqualTo(HttpStatus.BAD_REQUEST);
      assertThat(response.getBody()).containsEntry("code", "VALIDATION_FAILED");
      assertThat((Map) response.getBody().get("errors")).containsKey("email");
    }
  }

  // -------------------------------------------------------------------
  // AC03 — E-mail já cadastrado é rejeitado
  // -------------------------------------------------------------------
  @Test
  void ac03_rejectsDuplicatedEmail() {
    String email = uniqueEmail();
    Map<String, String> payload = Map.of("email", email, "password", VALID_PASSWORD);

    ResponseEntity<Map> first = http.postForEntity(url(REGISTER_URL), payload, Map.class);
    assertThat(first.getStatusCode()).isEqualTo(HttpStatus.CREATED);

    ResponseEntity<Map> second = http.postForEntity(url(REGISTER_URL), payload, Map.class);
    assertThat(second.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(second.getBody()).containsEntry("code", "EMAIL_ALREADY_REGISTERED");
  }

  @Test
  void ac03_rejectsDuplicatedEmailRegardlessOfLetterCase() {
    String email = uniqueEmail();

    ResponseEntity<Map> first =
        http.postForEntity(
            url(REGISTER_URL),
            Map.of("email", email.toLowerCase(), "password", VALID_PASSWORD),
            Map.class);
    assertThat(first.getStatusCode()).isEqualTo(HttpStatus.CREATED);

    // Account.normalizeEmail() faz trim + lowercase antes de salvar, então um
    // cadastro com o mesmo email em outra caixa deve colidir.
    ResponseEntity<Map> second =
        http.postForEntity(
            url(REGISTER_URL),
            Map.of("email", email.toUpperCase(), "password", VALID_PASSWORD),
            Map.class);
    assertThat(second.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(second.getBody()).containsEntry("code", "EMAIL_ALREADY_REGISTERED");
  }

  // -------------------------------------------------------------------
  // AC04 — Senha fraca é rejeitada (casos extremos)
  // -------------------------------------------------------------------
  @Test
  void ac04_rejectsPasswordWithElevenCharacters() {
    // Um caractere abaixo do mínimo real (@Size(min = 12)).
    ResponseEntity<Map> response =
        http.postForEntity(
            url(REGISTER_URL),
            Map.of("email", uniqueEmail(), "password", "Ab1defghijk"), // 11 chars
            Map.class);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(response.getBody()).containsEntry("code", "VALIDATION_FAILED");
  }

  @Test
  void ac04_acceptsPasswordAtTwelveCharacterBoundary() {
    ResponseEntity<Map> response =
        http.postForEntity(
            url(REGISTER_URL),
            Map.of("email", uniqueEmail(), "password", "Ab1defghijkl"), // exatamente 12 chars
            Map.class);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
  }

  /**
   * ⚠️ GAP ENCONTRADO — não é bug deste teste, é uma lacuna real na implementação atual.
   *
   * <p>{@code AuthDtos.RegisterRequest} só valida tamanho ({@code @Size(min = 12, max = 72)}). Não
   * existe nenhuma checagem de composição (letra + número) em {@code AuthService} nem em nenhum
   * validator customizado. Ou seja, hoje uma senha de 12+ caracteres só com letras (ex.: {@code
   * "somenteletras"}) é ACEITA pelo backend — o que contradiz o que a issue #7 pede explicitamente
   * para AC04 ("somente letras; somente números" deveriam ser rejeitadas).
   *
   * <p>Por instrução da própria issue #7 ("não inclui: implementar ou corrigir... os erros
   * encontrados devem ser relatados em bug requests separados"), não implementei a correção aqui.
   * Este teste fica como especificação do comportamento correto, desabilitado até a regra de
   * composição ser implementada — ver bug-relatorio-senha-sem-composicao.md.
   */
  @Disabled(
      "Gap conhecido: backend não valida composição de senha — ver bug-relatorio-senha-sem-composicao.md")
  @Test
  void ac04_rejectsPasswordWithLettersOnly() {
    ResponseEntity<Map> response =
        http.postForEntity(
            url(REGISTER_URL),
            Map.of("email", uniqueEmail(), "password", "somenteletras"), // 13 letras, sem número
            Map.class);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
  }

  @Disabled(
      "Gap conhecido: backend não valida composição de senha — ver bug-relatorio-senha-sem-composicao.md")
  @Test
  void ac04_rejectsPasswordWithDigitsOnly() {
    ResponseEntity<Map> response =
        http.postForEntity(
            url(REGISTER_URL),
            Map.of("email", uniqueEmail(), "password", "123456789012"), // 12 dígitos, sem letra
            Map.class);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
  }

  // -------------------------------------------------------------------
  // AC05 — Campos obrigatórios vazios são rejeitados
  // -------------------------------------------------------------------
  @Test
  void ac05_rejectsEmptyEmail() {
    ResponseEntity<Map> response =
        http.postForEntity(
            url(REGISTER_URL), Map.of("email", "", "password", VALID_PASSWORD), Map.class);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat((Map) response.getBody().get("errors")).containsKey("email");
  }

  @Test
  void ac05_rejectsEmptyPassword() {
    ResponseEntity<Map> response =
        http.postForEntity(
            url(REGISTER_URL), Map.of("email", uniqueEmail(), "password", ""), Map.class);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat((Map) response.getBody().get("errors")).containsKey("password");
  }

  @Test
  void ac05_rejectsMissingFieldsEntirely() {
    ResponseEntity<Map> response = http.postForEntity(url(REGISTER_URL), Map.of(), Map.class);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(response.getBody()).containsEntry("code", "VALIDATION_FAILED");
  }

  // -------------------------------------------------------------------
  // AC06 — Sessão autenticada é iniciada após cadastro bem-sucedido
  // -------------------------------------------------------------------
  @Test
  void ac06_accessTokenFromRegistrationAuthenticatesSubsequentRequest() {
    ResponseEntity<Map> registration =
        http.postForEntity(
            url(REGISTER_URL),
            Map.of("email", uniqueEmail(), "password", VALID_PASSWORD),
            Map.class);
    assertThat(registration.getStatusCode()).isEqualTo(HttpStatus.CREATED);

    String accessToken = (String) registration.getBody().get("accessToken");

    HttpHeaders headers = new HttpHeaders();
    headers.setBearerAuth(accessToken);

    // Não existe endpoint "/me" no projeto; GET /api/tasks exige autenticação e serve
    // como prova de que a sessão está ativa, igual ApiIntegrationTest já faz.
    ResponseEntity<String> protectedResponse =
        http.exchange(url("/api/tasks"), HttpMethod.GET, new HttpEntity<>(headers), String.class);

    assertThat(protectedResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
  }

  private String url(String path) {
    return "http://localhost:" + port + path;
  }
}
