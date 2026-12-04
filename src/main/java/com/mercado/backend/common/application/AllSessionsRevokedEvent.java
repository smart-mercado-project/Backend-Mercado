package com.mercado.backend.common.application;

import java.util.UUID;

/** Published when all of a user's device sessions were revoked (logout from every device). */
public record AllSessionsRevokedEvent(UUID userId) {}
