package com.mercado.backend.capture.api;

import com.mercado.backend.capture.application.LabelReadingService;
import com.mercado.backend.capture.application.ProduceCatalogService;
import com.mercado.backend.common.api.ApiProblemDetail;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.Duration;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/capture")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(
    name = "Capture",
    description =
        "Reads shelf labels and produce signs from the text the device's OCR extracted, so the "
            + "shopper types less when adding cart lines.")
public class CaptureController {
  static final String READING_EXAMPLE =
      """
      {"kind":"SHELF_LABEL","interpreter":"LLM",\
      "interpreterVersion":"llm-label-2@gemini/gemini-3.5-flash-lite","confidence":"HIGH",\
      "prices":[{"amount":"4.79","type":"REGULAR","selected":true}],\
      "unitPrice":{"amount":"23.95","unit":"KG"},\
      "product":{"name":"Biscoito Amanteigado Triplo","brand":"Vitarella",\
      "packageContent":{"quantity":"200","unit":"G"}},"gtin":"7896213004576",\
      "priceConsistency":"MATCHES","warnings":[]}""";

  private final LabelReadingService readings;
  private final ProduceCatalogService produce;
  private final CaptureApiMapper mapper;

  @PostMapping("/label-readings")
  @Operation(
      summary = "Read a shelf label or produce sign",
      description =
          "Interprets the OCR lines of one photographed label and, when sent, the crop of the "
              + "label. Returns candidate prices (at most one selected), the printed unit price, "
              + "product fields and warnings for the shopper to confirm. Nothing is stored, and "
              + "nothing read creates a catalog product. When the language model is unavailable "
              + "or over its limits, deterministic rules answer instead (`interpreter: RULES`); "
              + "the provider never causes an error response.")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "The reading; `confidence: NONE` when nothing readable was found.",
        content =
            @Content(
                schema = @Schema(implementation = CaptureDtos.LabelReadingResponse.class),
                examples = @ExampleObject(value = READING_EXAMPLE))),
    @ApiResponse(
        responseCode = "400",
        description =
            "`VALIDATION_FAILED` for invalid fields; `INVALID_LABEL_IMAGE` when the image is not "
                + "base64.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class))),
    @ApiResponse(
        responseCode = "401",
        description = "Unauthenticated request.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class))),
    @ApiResponse(
        responseCode = "404",
        description = "`SKU_NOT_FOUND`: `context.skuId` is not an active catalog product.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class)))
  })
  public ResponseEntity<CaptureDtos.LabelReadingResponse> read(
      @AuthenticationPrincipal Jwt jwt,
      @Valid @RequestBody CaptureDtos.LabelReadingRequest request) {
    return ResponseEntity.ok()
        .header(HttpHeaders.CACHE_CONTROL, "no-store")
        .body(
            mapper.toResponse(
                readings.read(UUID.fromString(jwt.getSubject()), mapper.toCommand(request))));
  }

  @GetMapping("/produce")
  @Operation(
      summary = "List produce items",
      description =
          "The reference list of loose fruits and vegetables: species and their varieties, with "
              + "regional synonyms for search, category and default unit. Send an item's `slug` "
              + "as `produceSlug` when adding it to the cart. The list changes rarely; clients "
              + "may keep it for offline use.")
  @ApiResponses({
    @ApiResponse(
        responseCode = "200",
        description = "Active produce items.",
        content =
            @Content(schema = @Schema(implementation = CaptureDtos.ProduceListResponse.class))),
    @ApiResponse(
        responseCode = "401",
        description = "Unauthenticated request.",
        content = @Content(schema = @Schema(implementation = ApiProblemDetail.class)))
  })
  public ResponseEntity<CaptureDtos.ProduceListResponse> produce() {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.maxAge(Duration.ofMinutes(10)).cachePrivate())
        .body(mapper.toResponse(produce.list()));
  }
}
