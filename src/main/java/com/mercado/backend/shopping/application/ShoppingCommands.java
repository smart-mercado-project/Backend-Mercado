package com.mercado.backend.shopping.application;

import com.mercado.backend.capture.application.CaptureFeedback;
import com.mercado.backend.shopping.model.CartPriceSource;
import com.mercado.backend.shopping.model.EntryMethod;
import java.math.BigDecimal;
import java.util.UUID;

/** Inputs of the shopping use cases, independent of the HTTP representation. */
public final class ShoppingCommands {
  private ShoppingCommands() {}

  /**
   * Optionally starts from a private saved list; its contents are copied into the trip. A non-null
   * {@code id} is chosen by the client and makes a repeated start return the same session.
   */
  public record StartShoppingSession(UUID id, BigDecimal budgetAmount, UUID shoppingListId) {}

  /** {@code budgetPresent} distinguishes "remove the budget" (null) from "leave it unchanged". */
  public record ChangeBudget(boolean budgetPresent, BigDecimal budgetAmount) {}

  public record PackageContent(BigDecimal quantity, String unit) {}

  /**
   * Adds a line from one of four origins: manual entry (name only), a catalog SKU ({@code skuId}),
   * a scanned barcode ({@code barcode}), or a history or comparison suggestion. A recognized
   * catalog presentation supplies the identity. An unknown barcode remains a private manual line.
   * The price always comes from the shopper. {@code entryMethod} and {@code priceSource} record how
   * the client filled the line in; null means {@code MANUAL}. {@code captureFeedback} is what the
   * produce model answered for a line recognized from a photo. A non-null {@code id} is chosen by
   * the client and makes a repeated add return the session without a second line.
   */
  public record AddCartItem(
      UUID id,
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
      String priceUnit,
      EntryMethod entryMethod,
      CartPriceSource priceSource,
      String produceSlug,
      CaptureFeedback captureFeedback) {

    public EntryMethod entryMethodOrDefault() {
      return entryMethod == null ? EntryMethod.MANUAL : entryMethod;
    }

    public CartPriceSource priceSourceOrDefault() {
      return priceSource == null ? CartPriceSource.MANUAL : priceSource;
    }
  }

  /**
   * Null leaves a field unchanged; descriptive fields are editable only on manual lines. A null
   * {@code priceSource} with a changed price records a shopper correction ({@code MANUAL}).
   */
  public record UpdateCartItem(
      String name,
      String brand,
      String variant,
      PackageContent packageContent,
      BigDecimal quantity,
      String unit,
      BigDecimal priceAmount,
      String priceUnit,
      CartPriceSource priceSource,
      String produceSlug) {}
}
