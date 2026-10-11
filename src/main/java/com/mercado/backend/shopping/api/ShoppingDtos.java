package com.mercado.backend.shopping.api;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonSetter;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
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
      @Schema(description = "Reserved. Starting from a shopping list is not supported yet.")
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
      @Schema(type = "string", example = "500")
          @NotNull
          @DecimalMin(value = "0", inclusive = false)
          @Digits(integer = 12, fraction = 6)
          BigDecimal quantity,
      @Schema(example = "G") @NotBlank @Size(max = 32) String unit) {}

  @Schema(
      name = "AddCartItemRequest",
      description =
          "A catalog SKU (Stock Keeping Unit) identifies one specific, selectable product "
              + "presentation. Manual entry needs `name`. Send `skuId` for the selected catalog "
              + "presentation, or `barcode` for a scanned code (an unknown code with a `name` "
              + "registers a shared provisional catalog presentation). Catalog data fills absent "
              + "descriptive fields. The price is always required and applies to one `priceUnit` "
              + "(default: `unit`).")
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
                      + "accepted. An unknown GTIN can create a provisional catalog presentation "
                      + "when sent with `name`; the code does not provide a price.",
              example = "7891000100103")
          @Size(max = 14)
          String barcode,
      @Schema(description = "Reserved for checklist links; not supported yet.")
          UUID sessionListItemId,
      @Schema(example = "Café torrado e moído") @Size(max = 200) String name,
      @Schema(example = "Pilão") @Size(max = 120) String brand,
      @Schema(example = "Extraforte") @Size(max = 160) String variant,
      @Valid PackageContentRequest packageContent,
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
      @Schema(example = "PACKAGE") @Size(max = 32) String priceUnit) {}

  @Schema(
      name = "UpdateCartItemRequest",
      description =
          "Absent fields stay unchanged. An empty `brand` or `variant` clears it. The catalog "
              + "product of a line cannot change.")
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
      @Size(max = 32) String priceUnit) {}

  @Schema(name = "SubstituteCartItemRequest")
  public record SubstituteRequest(@NotNull @Valid AddCartItemRequest replacement) {}

  @Schema(name = "ShoppingSession")
  public record SessionResponse(
      UUID id,
      @Schema(example = "ACTIVE") String status,
      @Schema(example = "BRL") String currency,
      @Schema(example = "200.50") String budgetAmount,
      Instant startedAt,
      Instant completedAt,
      List<CartItemResponse> items,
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
      @Schema(example = "Café torrado e moído") String name,
      @Schema(example = "Pilão") String brand,
      @Schema(example = "Extraforte") String variant,
      QuantityResponse packageContent,
      @Schema(example = "4") String quantity,
      @Schema(example = "PACKAGE") String unit,
      @Schema(example = "13.90") String priceAmount,
      @Schema(example = "PACKAGE") String priceUnit,
      @Schema(example = "55.60") String lineTotal,
      @Schema(description = "Price per KG or L when it can be derived.")
          PriceResponse comparablePrice,
      @Schema(description = "External catalog attribution for catalog products.")
          SourceResponse source,
      @Schema(description = "True for products registered by shoppers; absent for manual items.")
          Boolean contributedByShoppers,
      Instant addedAt,
      Instant updatedAt) {}

  @Schema(name = "CartQuantity")
  public record QuantityResponse(
      @Schema(example = "500") String quantity, @Schema(example = "G") String unit) {}

  @Schema(name = "ComparablePrice")
  public record PriceResponse(
      @Schema(example = "27.80") String amount, @Schema(example = "KG") String unit) {}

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
