package com.mercado.backend.shopping.api;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonSetter;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Shopping requests accept decimals as JSON strings or numbers; responses always send money and
 * quantities as strings. Units are identified by code, such as {@code KG} or {@code PACKAGE}.
 */
public final class ShoppingDtos {
  static final String ENTRY_METHODS =
      "MANUAL|BARCODE|CATALOG_SEARCH|HISTORY|SHELF_LABEL|PRODUCE_SIGN|PRODUCE_LIST|PRODUCE_CAMERA";
  static final String PRICE_SOURCES = "MANUAL|SHELF_LABEL|PRODUCE_SIGN";
  static final String SLUG = "^[a-z0-9]+(-[a-z0-9]+)*$";

  private ShoppingDtos() {}

  @Schema(name = "StartShoppingSessionRequest")
  public record StartSessionRequest(
      @Schema(
              type = "string",
              example = "200.50",
              description = "Optional informational ceiling; omit it to shop without a budget.")
          @DecimalMin("0.00")
          @Digits(integer = 12, fraction = 2)
          BigDecimal budgetAmount,
      @Schema(description = "Optional private list copied into the session checklist.")
          UUID shoppingListId) {}

  /** Tracks whether {@code budgetAmount} was sent, so null can mean "remove the budget". */
  @Schema(
      name = "UpdateShoppingSessionRequest",
      description =
          "`budgetAmount` replaces the budget, `null` removes it, and an absent field leaves it "
              + "unchanged.")
  public static final class UpdateSessionRequest {
    @Schema(type = "string", example = "250.00", nullable = true)
    @DecimalMin("0.00")
    @Digits(integer = 12, fraction = 2)
    private BigDecimal budgetAmount;

    private boolean budgetAmountPresent;

    public BigDecimal getBudgetAmount() {
      return budgetAmount;
    }

    @JsonSetter("budgetAmount")
    public void setBudgetAmount(BigDecimal budgetAmount) {
      this.budgetAmount = budgetAmount;
      this.budgetAmountPresent = true;
    }

    @JsonIgnore
    public boolean isBudgetAmountPresent() {
      return budgetAmountPresent;
    }
  }

  @Schema(name = "PackageContent", description = "Net content of one package, such as 500 G.")
  public record PackageContentRequest(
      @Schema(type = "string", example = "395")
          @NotNull
          @DecimalMin(value = "0", inclusive = false)
          @Digits(integer = 12, fraction = 6)
          BigDecimal quantity,
      @Schema(example = "G") @NotBlank @Size(max = 32) String unit) {}

  @Schema(
      name = "AddCartItemRequest",
      description =
          "A catalog SKU (Stock Keeping Unit) identifies one specific, selectable product "
              + "presentation. Send `skuId` after catalog lookup, or `barcode` to resolve a local "
              + "catalog entry. A catalog match supplies read-only identity fields; conflicting "
              + "descriptions return `CATALOG_IDENTITY_MISMATCH`. An unknown barcode with `name` "
              + "creates a private manual line, not a shared SKU. The price applies to one "
              + "`priceUnit` (default: `unit`).")
  public record AddCartItemRequest(
      @Schema(
              description =
                  "ID of one specific catalog presentation (SKU). Use it for a catalog choice; "
                      + "do not send it with barcode.")
          UUID skuId,
      @Schema(
              description =
                  "GTIN (Global Trade Item Number): a standardized trade-item identifier commonly "
                      + "encoded in a retail barcode. Supply 8, 12, 13, or 14 digits with a valid "
                      + "check digit; restricted store-internal and variable-weight codes are not "
                      + "accepted. An unknown GTIN with `name` remains a private manual cart line; "
                      + "the code does not provide a price.",
              example = "7891000100103")
          @Size(max = 14)
          String barcode,
      @Schema(description = "Optional entry of this session's checklist, selected manually.")
          UUID sessionListItemId,
      @Schema(
              description =
                  "Manual line description; must match the catalog name if a SKU resolves.",
              example = "Leite Condensado Integral moça")
          @Size(max = 200)
          String name,
      @Schema(
              description = "Manual line brand; must match the catalog brand if a SKU resolves.",
              example = "Nestlé")
          @Size(max = 120)
          String brand,
      @Schema(
              description =
                  "Manual line variant; must match the catalog variant if a SKU resolves.")
          @Size(max = 160)
          String variant,
      @Schema(description = "Manual line contents; must match catalog contents if a SKU resolves.")
          @Valid
          PackageContentRequest packageContent,
      @Schema(type = "string", example = "4")
          @NotNull
          @DecimalMin(value = "0", inclusive = false)
          @Digits(integer = 12, fraction = 6)
          BigDecimal quantity,
      @Schema(example = "PACKAGE") @NotBlank @Size(max = 32) String unit,
      @Schema(type = "string", example = "13.90")
          @NotNull
          @DecimalMin("0.00")
          @Digits(integer = 12, fraction = 2)
          BigDecimal priceAmount,
      @Schema(example = "PACKAGE") @Size(max = 32) String priceUnit,
      @Schema(
              description =
                  "How the client filled in the line's identity. Defaults to MANUAL and never "
                      + "changes afterwards.",
              allowableValues = {
                "MANUAL",
                "BARCODE",
                "CATALOG_SEARCH",
                "HISTORY",
                "SHELF_LABEL",
                "PRODUCE_SIGN",
                "PRODUCE_LIST",
                "PRODUCE_CAMERA"
              },
              example = "BARCODE")
          @Pattern(regexp = ENTRY_METHODS)
          String entryMethod,
      @Schema(
              description =
                  "How the client filled in the price: typed by the shopper or read from a shelf "
                      + "label or produce sign. Defaults to MANUAL.",
              allowableValues = {"MANUAL", "SHELF_LABEL", "PRODUCE_SIGN"},
              example = "SHELF_LABEL")
          @Pattern(regexp = PRICE_SOURCES)
          String priceSource,
      @Schema(
              description =
                  "Produce item this line names (`slug` from GET /api/capture/produce). Only for "
                      + "lines without `skuId` or `barcode`; its name is used when `name` is absent.",
              example = "tomate-italiano")
          @Size(max = 60)
          String produceSlug,
      @Schema(
              description =
                  "What the on-device produce model answered for the photo, sent with "
                      + "`entryMethod` PRODUCE_CAMERA. Without `produceSlug` it records a rejected "
                      + "suggestion. Stored without the user or the line to measure the model.")
          @Valid
          CaptureFeedbackRequest captureFeedback) {}

  @Schema(
      name = "CaptureFeedback",
      description = "The produce model's top answer for the photo behind a cart line.")
  public record CaptureFeedbackRequest(
      @Schema(description = "Version of the model that ran.", example = "produce-v1")
          @NotBlank
          @Size(max = 40)
          @Pattern(regexp = SLUG)
          String modelVersion,
      @Schema(
              description = "The model's top label: a species, or `other` for \"not found\".",
              example = "tomate")
          @NotBlank
          @Size(max = 60)
          @Pattern(regexp = SLUG)
          String suggestedLabel,
      @Schema(
              type = "string",
              description = "Probability of `suggestedLabel`, from 0 to 1; kept to 4 decimals.",
              example = "0.8731")
          @NotNull
          @DecimalMin("0")
          @DecimalMax("1")
          BigDecimal confidence) {}

  @Schema(
      name = "UpdateCartItemRequest",
      description =
          "Absent fields stay unchanged. Name, brand, variant and package contents are editable "
              + "only for manual lines without a SKU; catalog lines accept quantity and price "
              + "updates only. An empty `brand` or `variant` clears it on a manual line. A changed "
              + "`priceAmount` without `priceSource` records a shopper correction (MANUAL).")
  public record UpdateCartItemRequest(
      @Size(max = 200) String name,
      @Size(max = 120) String brand,
      @Size(max = 160) String variant,
      @Valid PackageContentRequest packageContent,
      @Schema(type = "string", example = "2")
          @DecimalMin(value = "0", inclusive = false)
          @Digits(integer = 12, fraction = 6)
          BigDecimal quantity,
      @Size(max = 32) String unit,
      @Schema(type = "string", example = "12.89")
          @DecimalMin("0.00")
          @Digits(integer = 12, fraction = 2)
          BigDecimal priceAmount,
      @Size(max = 32) String priceUnit,
      @Schema(
              description = "How the new price was filled in; absent keeps or resets it.",
              allowableValues = {"MANUAL", "SHELF_LABEL", "PRODUCE_SIGN"},
              example = "MANUAL")
          @Pattern(regexp = PRICE_SOURCES)
          String priceSource,
      @Schema(
              description =
                  "Names a manual line after a produce item; its name replaces the line's name "
                      + "unless `name` is sent. Not allowed on catalog lines.",
              example = "tomate-italiano")
          @Size(max = 60)
          String produceSlug) {}

  @Schema(name = "SubstituteCartItemRequest")
  public record SubstituteRequest(@NotNull @Valid AddCartItemRequest replacement) {}

  public record ChecklistStatusRequest(@NotNull String status) {}

  @Schema(description = "Send sessionListItemId explicitly; null removes the link.")
  public static final class ChecklistLinkRequest {
    private UUID sessionListItemId;
    private boolean present;

    public UUID getSessionListItemId() {
      return sessionListItemId;
    }

    @JsonSetter("sessionListItemId")
    public void setSessionListItemId(UUID sessionListItemId) {
      this.sessionListItemId = sessionListItemId;
      this.present = true;
    }

    @JsonIgnore
    public boolean isPresent() {
      return present;
    }
  }

  @Schema(name = "ShoppingSession")
  public record SessionResponse(
      UUID id,
      @Schema(example = "ACTIVE") String status,
      @Schema(example = "BRL") String currency,
      @Schema(example = "200.50") String budgetAmount,
      UUID shoppingListId,
      String shoppingListName,
      Instant startedAt,
      Instant completedAt,
      List<CartItemResponse> items,
      List<ChecklistItemResponse> checklist,
      List<SubstitutionResponse> substitutions,
      SummaryResponse summary) {}

  @Schema(name = "CartSummary", description = "Calculated by the server from the active lines.")
  public record SummaryResponse(
      @Schema(example = "2") int itemCount,
      @Schema(example = "111.20") String totalAmount,
      @Schema(
              example = "89.30",
              description = "Budget minus total; negative when over budget; absent without budget.")
          String remainingAmount,
      @Schema(example = "55", description = "Absent without a positive budget.")
          Integer budgetUsedPercent,
      boolean overBudget) {}

  @Schema(name = "CartItem")
  public record CartItemResponse(
      UUID id,
      UUID skuId,
      UUID sessionListItemId,
      @Schema(example = "Leite Condensado Integral moça") String name,
      @Schema(example = "Nestlé") String brand,
      String variant,
      QuantityResponse packageContent,
      @Schema(example = "4") String quantity,
      @Schema(example = "PACKAGE") String unit,
      @Schema(example = "13.90") String priceAmount,
      @Schema(example = "PACKAGE") String priceUnit,
      @Schema(example = "BARCODE", description = "How the line's identity was filled in.")
          String entryMethod,
      @Schema(example = "SHELF_LABEL", description = "How the line's price was filled in.")
          String priceSource,
      @Schema(example = "55.60") String lineTotal,
      @Schema(description = "Price per KG or L when it can be derived.")
          PriceResponse comparablePrice,
      @Schema(description = "External catalog attribution for catalog products.")
          SourceResponse source,
      @Schema(description = "Produce item the line names; absent for other lines.")
          ProduceResponse produce,
      @Schema(description = "True for products registered by shoppers; absent for manual items.")
          Boolean contributedByShoppers,
      Instant addedAt,
      Instant updatedAt) {}

  public record ChecklistItemResponse(
      UUID id,
      UUID sourceListItemId,
      UUID skuId,
      String name,
      String brand,
      String variant,
      QuantityResponse packageContent,
      String plannedQuantity,
      String plannedUnit,
      int position,
      String status,
      List<UUID> activeCartItemIds) {}

  @Schema(name = "CartQuantity")
  public record QuantityResponse(
      @Schema(example = "395") String quantity, @Schema(example = "G") String unit) {}

  @Schema(name = "ComparablePrice")
  public record PriceResponse(
      @Schema(example = "35.19") String amount, @Schema(example = "KG") String unit) {}

  @Schema(name = "CartItemProduce")
  public record ProduceResponse(
      @Schema(example = "tomate-italiano") String slug,
      @Schema(example = "Tomate italiano") String name,
      @Schema(example = "tomate") String species) {}

  @Schema(name = "CartItemSource")
  public record SourceResponse(
      @Schema(example = "open-food-facts") String code,
      @Schema(example = "Open Food Facts") String displayName,
      String licenseName,
      String licenseUrl,
      String attributionUrl) {}

  @Schema(
      name = "CartItemSubstitution",
      description =
          "An applied replacement. `estimatedSavingsAmount` is a decision-time estimate (zero when "
              + "the replacement costs more), not realized savings.")
  public record SubstitutionResponse(
      UUID id,
      UUID sourceItemId,
      UUID replacementItemId,
      String originalTotalAmount,
      String replacementTotalAmount,
      String estimatedSavingsAmount,
      Instant appliedAt) {}
}
