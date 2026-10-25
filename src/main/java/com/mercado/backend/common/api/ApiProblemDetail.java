package com.mercado.backend.common.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Map;

/** OpenAPI shape for the RFC 9457 problem responses produced by {@link ApiExceptionHandler}. */
@Schema(
    name = "ApiProblemDetail",
    description =
        "RFC 9457 Problem Details response. The code field is the stable client-facing error "
            + "identifier. The errors map is included for request validation failures.")
public record ApiProblemDetail(
    @Schema(description = "URI identifying the problem type.") String type,
    @Schema(description = "Short, human-readable summary.") String title,
    @Schema(description = "HTTP status code.", example = "400") Integer status,
    @Schema(description = "Human-readable explanation of this occurrence.") String detail,
    @Schema(description = "URI identifying this specific occurrence.") String instance,
    @Schema(
            description =
                "Stable application error code, for example VALIDATION_FAILED or "
                    + "INVALID_CREDENTIALS.",
            example = "VALIDATION_FAILED")
        String code,
    @Schema(
            description =
                "Field-to-message map included when request validation fails; otherwise absent.")
        Map<String, String> errors) {}
