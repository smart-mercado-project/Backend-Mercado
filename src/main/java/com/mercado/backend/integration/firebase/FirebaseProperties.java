package com.mercado.backend.integration.firebase;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.push.firebase")
public record FirebaseProperties(String credentials) {}
