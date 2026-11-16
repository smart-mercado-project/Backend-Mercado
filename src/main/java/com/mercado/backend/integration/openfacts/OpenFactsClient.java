package com.mercado.backend.integration.openfacts;

import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Optional;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Reads one product from an Open Facts database through the public read API. */
class OpenFactsClient {
  static final String FIELDS =
      "code,product_name,product_name_pt,generic_name,brands,quantity,product_quantity,"
          + "product_quantity_unit,categories_tags,image_front_url,last_modified_t";

  private final RestClient http;
  private final JsonMapper json;

  /** A host that does not accept the connection by then is down; no need to wait for the rest. */
  private static final Duration MAX_CONNECT_TIMEOUT = Duration.ofSeconds(1);

  OpenFactsClient(OpenFactsProperties properties, RestClient.Builder builder, JsonMapper json) {
    Duration connectTimeout =
        properties.timeout().compareTo(MAX_CONNECT_TIMEOUT) < 0
            ? properties.timeout()
            : MAX_CONNECT_TIMEOUT;
    HttpClient httpClient = HttpClient.newBuilder().connectTimeout(connectTimeout).build();
    JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
    requestFactory.setReadTimeout(properties.timeout());
    this.http =
        builder
            .requestFactory(requestFactory)
            .defaultHeader(HttpHeaders.USER_AGENT, properties.userAgent())
            .defaultHeader(HttpHeaders.ACCEPT, "application/json")
            .build();
    this.json = json;
  }

  /** Returns the product node, or empty when the database does not know the code. */
  Optional<JsonNode> fetchProduct(OpenFactsProperties.Database database, String code) {
    String body;
    try {
      body =
          http.get()
              .uri(database.baseUrl() + "/api/v2/product/{code}?fields={fields}", code, FIELDS)
              .headers(headers -> authenticate(headers, database))
              .exchange(
                  (request, response) -> {
                    if (response.getStatusCode().isSameCodeAs(HttpStatus.NOT_FOUND)) {
                      return null;
                    }
                    if (!response.getStatusCode().is2xxSuccessful()) {
                      throw new OpenFactsUnavailableException(
                          database.code() + " answered HTTP " + response.getStatusCode().value(),
                          null);
                    }
                    return new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8);
                  });
    } catch (RestClientException exception) {
      throw new OpenFactsUnavailableException(database.code() + " is unavailable", exception);
    }
    if (body == null) {
      return Optional.empty();
    }
    JsonNode root = json.readTree(body);
    if (root.path("status").asInt(0) != 1 || !root.path("product").isObject()) {
      return Optional.empty();
    }
    return Optional.of(root.path("product"));
  }

  private static void authenticate(HttpHeaders headers, OpenFactsProperties.Database database) {
    if (database.hasBasicAuth()) {
      String credentials = database.username() + ":" + database.password();
      headers.set(
          HttpHeaders.AUTHORIZATION,
          "Basic "
              + Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8)));
    }
  }
}
