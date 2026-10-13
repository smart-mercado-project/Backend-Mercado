package com.mercado.backend.shopping.application;

import java.math.BigDecimal;
import java.util.UUID;

/** Inputs of the shopping use cases, independent of the HTTP representation. */
public final class ShoppingCommands {
  private ShoppingCommands() {}

  /** {@code shoppingListId} is reserved for starting from a list, which is not supported yet. */
  public record StartShoppingSession(BigDecimal budgetAmount, UUID shoppingListId) {}

  /** {@code budgetPresent} distinguishes "remove the budget" (null) from "leave it unchanged". */
  public record ChangeBudget(boolean budgetPresent, BigDecimal budgetAmount) {}

  public record PackageContent(BigDecimal quantity, String unit) {}

  /**
   * Adds a line from one of four origins: manual entry (name only), a catalog SKU ({@code skuId}),
   * a scanned barcode ({@code barcode}), or a history or comparison suggestion. A recognized
   * catalog presentation supplies the identity. An unknown barcode remains a private manual line.
   * The price always comes from the shopper.
   */
  public record AddCartItem(
      UUID skuId,
      String barcode,
      UUID sessionListItemId,
      String name,
      String brand,
      String variant,
      PackageContent packageContent,
      BigDecimal quantity,
      String unit,
      BigDecimal priceAmount,
      String priceUnit) {}

  /** Null leaves a field unchanged; descriptive fields are editable only on manual lines. */
  public record UpdateCartItem(
      String name,
      String brand,
      String variant,
      PackageContent packageContent,
      BigDecimal quantity,
      String unit,
      BigDecimal priceAmount,
      String priceUnit) {}
}
