package com.example.backend.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {
  @Bean
  OpenAPI backendOpenApi(@Value("${API_URL:}") String apiUrl) {
    OpenAPI openApi =
        new OpenAPI()
            .info(
                new Info()
                    .title("Backend API")
                    .version("1.0.0")
                    .description(
                        """
                    ## Authentication and session renewal

                    This API uses the same JSON and bearer-token contract for native applications and browser clients. Registration and login return `accessToken` and `refreshToken` in the response body. The access token is a short-lived JWT; the refresh token is a random opaque value. Neither response includes a separate user ID: the account ID is the JWT `sub` claim.

                    Send the access token as `Authorization: Bearer <accessToken>` to protected endpoints. Access tokens last 15 minutes by default. Before expiration, call `POST /api/authentication/refresh` with `{"refreshToken":"<current-refresh-token>"}`. The response contains a new access and refresh token. Replace both client-side values together, and serialize refresh calls so concurrent requests cannot submit the same token.

                    Refresh tokens rotate on every successful renewal. The server stores only their SHA-256 hashes. Reuse of a rotated token revokes that device session. Expired, revoked, or reused tokens return `401` with `code: INVALID_REFRESH_TOKEN`; discard local credentials and sign in again.

                    Each login creates an independent device session with a 90-day absolute lifetime. Sessions do not expire from inactivity, and refresh does not extend the absolute limit. `POST /api/authentication/logout` accepts the current refresh token in its JSON body and revokes that session. `POST /api/authentication/logout-all` revokes every refresh session for the authenticated account. An already-issued access token can remain valid until its 15-minute expiration.

                    Store refresh tokens using platform-appropriate protected storage, such as Keychain on Apple platforms or Keystore-backed storage on Android. Browser JavaScript can read response-body tokens, so keep access tokens in memory where practical, carefully assess refresh-token persistence, and protect the browser application against XSS. Never write tokens to logs, analytics, or error reports. Use HTTPS outside local development. Browser applications must configure exact trusted origins with `CORS_ALLOWED_ORIGINS`; cookie credentials are not used by this API.
                    """))
            .components(
                new Components()
                    .addSecuritySchemes(
                        "bearerAuth",
                        new SecurityScheme()
                            .type(SecurityScheme.Type.HTTP)
                            .scheme("bearer")
                            .bearerFormat("JWT")));
    if (apiUrl != null && !apiUrl.isBlank()) {
      openApi.addServersItem(new Server().url(apiUrl));
    }
    return openApi;
  }
}
