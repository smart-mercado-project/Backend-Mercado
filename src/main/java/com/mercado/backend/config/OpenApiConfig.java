package com.mercado.backend.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.ExternalDocumentation;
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
                    .title("Mercadô API")
                    .version("1.0.0")
                    .description(
                        """
                        Mercadô's backend API is the application interface for a grocery-shopping platform. This reference describes the operations currently exposed and their request and response contracts.

                        The domain behind the API spans identity, reusable shopping plans, products and prices, active shopping, and purchase history. The Domain Model Guide explains these concepts, how they relate, and the behavior they represent.

                        [Open the Domain Model Guide →](/docs/domain-model.html)
                        """))
            .externalDocs(
                new ExternalDocumentation()
                    .description("Open the Domain Model Guide")
                    .url("/docs/domain-model.html"))
            .components(
                new Components()
                    .addSecuritySchemes(
                        "bearerAuth",
                        new SecurityScheme()
                            .type(SecurityScheme.Type.HTTP)
                            .scheme("bearer")
                            .bearerFormat("JWT")
                            .description(
                                "Short-lived access JWT sent as `Authorization: Bearer <token>`. "
                                    + "Refresh tokens are opaque body credentials, not bearer tokens.")));
    if (apiUrl != null && !apiUrl.isBlank()) {
      openApi.addServersItem(new Server().url(apiUrl));
    }
    return openApi;
  }
}
