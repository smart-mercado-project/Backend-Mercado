package com.mercado.backend.notification.application.port;

import java.util.Map;

public record PushMessage(String title, String body, Map<String, String> data) {}
