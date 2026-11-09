package com.mercado.backend.capture.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/** Label reading requests and answers. Money and quantities travel as strings. */
public final class CaptureDtos {
  /** Base64 of 400 KB, rounded up; checked before decoding. */
  static final int MAX_IMAGE_BASE64 = 546_200;

  private CaptureDtos() {}

  @Schema(
      name = "LabelReadingRequest",
      description =
          "Text the device's OCR read from one photographed label, with each line's box in image "
              + "pixels, and optionally the crop of the label. Nothing is stored.")
  public record LabelReadingRequest(
      @Schema(
              description =
                  "What was photographed. AUTO lets the server tell a shelf label from a produce "
                      + "sign; the answer's `kind` says which it chose.",
              allowableValues = {"AUTO", "SHELF_LABEL", "PRODUCE_SIGN"},
              example = "AUTO")
          @NotBlank
          @Pattern(regexp = "AUTO|SHELF_LABEL|PRODUCE_SIGN")
          String kind,
      @Schema(description = "Lines in any order; the server sorts them by position.")
          @NotNull
          @Size(min = 1, max = 60)
          List<@NotNull @Valid LineRequest> lines,
      @Schema(description = "Optional crop of the label, never the whole photo.") @Valid
          ImageRequest image,
      @Schema(description = "Optional context of the reading.") @Valid ContextRequest context) {}

  @Schema(name = "LabelLine")
  public record LineRequest(
      @Schema(example = "BISC AMANT TRIPLO VITARELLA 200G") @NotBlank @Size(max = 200) String text,
      @NotNull @Valid BoxRequest box) {}

  @Schema(name = "LabelLineBox", description = "Position and size of a line, in image pixels.")
  public record BoxRequest(
      @Schema(example = "12") @NotNull @PositiveOrZero @Max(10_000) Integer left,
      @Schema(example = "8") @NotNull @PositiveOrZero @Max(10_000) Integer top,
      @Schema(example = "300") @NotNull @Positive @Max(10_000) Integer width,
      @Schema(example = "18") @NotNull @Positive @Max(10_000) Integer height) {}

  @Schema(name = "LabelImage", description = "JPEG or WebP crop of the label, base64-encoded.")
  public record ImageRequest(
      @Schema(
              allowableValues = {"image/jpeg", "image/webp"},
              example = "image/jpeg")
          @NotBlank
          @Pattern(regexp = "image/(jpeg|webp)")
          String mediaType,
      @Schema(description = "Base64 data, up to 400 KB once decoded.")
          @NotBlank
          @Size(max = MAX_IMAGE_BASE64)
          String data) {}

  @Schema(name = "LabelReadingContext")
  public record ContextRequest(
      @Schema(
              description =
                  "The scanned catalog product. Enables checking that the label describes it and "
                      + "checking the unit price against the catalog contents.")
          UUID skuId) {}

  @Schema(name = "LabelReading")
  public record LabelReadingResponse(
      @Schema(example = "SHELF_LABEL") String kind,
      @Schema(
              description = "Which interpreter produced the reading.",
              allowableValues = {"LLM", "RULES"},
              example = "LLM")
          String interpreter,
      @Schema(
              description = "Version of the rules or of the prompt and model.",
              example = "llm-label-2@gemini/gemini-3.5-flash-lite")
          String interpreterVersion,
      @Schema(
              description =
                  "HIGH: prefill the price. MEDIUM: prefill and ask to check. LOW: let the "
                      + "shopper choose. NONE: nothing readable.",
              allowableValues = {"HIGH", "MEDIUM", "LOW", "NONE"},
              example = "HIGH")
          String confidence,
      @Schema(description = "Prices found; at most one is selected.") List<PriceResponse> prices,
      @Schema(description = "Printed price per KG, L or UNIT.") UnitPriceResponse unitPrice,
      ProductResponse product,
      @Schema(
              description = "Printed product code, when valid and unique.",
              example = "7896213004576")
          String gtin,
      @Schema(
              description = "Selected price divided by the contents against the unit price.",
              allowableValues = {"MATCHES", "MISMATCH", "UNKNOWN"},
              example = "MATCHES")
          String priceConsistency,
      @Schema(
              description = "Whether the label describes the scanned product; only with skuId.",
              allowableValues = {"MATCHES", "MISMATCH", "UNKNOWN"})
          String productMatch,
      @Schema(
              description =
                  "PRODUCT_MISMATCH, PRICE_INCONSISTENT, PRICE_NOT_IN_TEXT, MULTIBUY_NOT_APPLIED, "
                      + "MEMBER_PRICE_PRESENT.")
          List<String> warnings,
      @Schema(
              description =
                  "Produce item a sign names, from GET /api/capture/produce; send its slug as "
                      + "`produceSlug`. Only on produce signs.")
          ProduceMatchResponse produceMatch) {}

  @Schema(name = "LabelProduceMatch")
  public record ProduceMatchResponse(
      @Schema(example = "tomate-italiano") String slug,
      @Schema(example = "Tomate italiano") String name,
      @Schema(example = "tomate") String species) {}

  @Schema(name = "LabelPrice")
  public record PriceResponse(
      @Schema(example = "4.79") String amount,
      @Schema(
              allowableValues = {"REGULAR", "PROMOTIONAL", "MEMBER"},
              example = "REGULAR")
          String type,
      boolean selected) {}

  @Schema(name = "LabelUnitPrice")
  public record UnitPriceResponse(
      @Schema(example = "23.95") String amount,
      @Schema(
              allowableValues = {"KG", "L", "UNIT"},
              example = "KG")
          String unit) {}

  @Schema(name = "LabelProduct", description = "Product fields read on the label; all editable.")
  public record ProductResponse(
      @Schema(example = "Biscoito Amanteigado Triplo") String name,
      @Schema(example = "Vitarella") String brand,
      @Schema(description = "Contents, with Mercadô unit codes (G, KG, ML, L, UNIT).")
          ContentResponse packageContent) {}

  @Schema(name = "LabelContent")
  public record ContentResponse(
      @Schema(example = "200") String quantity, @Schema(example = "G") String unit) {}

  @Schema(
      name = "ProduceList",
      description = "Produce items, each species followed by its varieties.")
  public record ProduceListResponse(List<ProduceItemResponse> items) {}

  @Schema(
      name = "ProduceItem",
      description =
          "A loose fruit or vegetable to name a cart line: a species, or one of its varieties "
              + "(same `species`). Reference data, not a catalog product.")
  public record ProduceItemResponse(
      @Schema(example = "banana-prata") String slug,
      @Schema(example = "Banana prata") String name,
      @Schema(description = "Species shared by its varieties.", example = "banana") String species,
      @Schema(
              description = "Regional synonyms, lowercase and accent-free, for search.",
              example = "[\"macaxeira\", \"aipim\"]")
          List<String> aliases,
      ProduceCategoryResponse category,
      @Schema(description = "Unit the item is usually sold by.", example = "KG")
          String defaultUnit) {}

  @Schema(name = "ProduceCategory")
  public record ProduceCategoryResponse(
      @Schema(example = "produce-fruits") String slug,
      @Schema(example = "Fruits") String name,
      @Schema(example = "Produce > Fruits") String path) {}
}
