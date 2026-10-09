package com.mercado.backend.shopping.application;

import com.mercado.backend.catalog.application.CatalogQueryService;
import com.mercado.backend.catalog.application.InvalidGtinException;
import com.mercado.backend.catalog.application.ShopperProductDraft;
import com.mercado.backend.catalog.application.ShopperSkuService;
import com.mercado.backend.catalog.application.SkuNotFoundException;
import com.mercado.backend.catalog.application.SkuView;
import com.mercado.backend.catalog.model.Gtin;
import com.mercado.backend.measurement.application.IncompatibleUnitsException;
import com.mercado.backend.measurement.application.MeasurementUnitCatalog;
import com.mercado.backend.measurement.application.Unit;
import com.mercado.backend.shopping.model.CartItem;
import com.mercado.backend.shopping.model.CartItemDetails;
import com.mercado.backend.shopping.model.CartItemStatus;
import com.mercado.backend.shopping.model.ShoppingSession;
import com.mercado.backend.shopping.repository.CartItemRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CartItemService {
  private final ShoppingSessionService sessions;
  private final ShoppingSessionViews views;
  private final CartItemRepository items;
  private final CatalogQueryService catalog;
  private final ShopperSkuService shopperSkus;
  private final MeasurementUnitCatalog units;
  private final Clock clock;

  @Transactional
  public ShoppingSessionView add(
      UUID userId, UUID sessionId, ShoppingCommands.AddCartItem command) {
    ShoppingSession session = sessions.lockActive(userId, sessionId);
    items.save(CartItem.create(session.getId(), resolve(userId, command), Instant.now(clock)));
    return views.assemble(session);
  }

  @Transactional
  public ShoppingSessionView update(
      UUID userId, UUID sessionId, UUID itemId, ShoppingCommands.UpdateCartItem command) {
    ShoppingSession session = sessions.lockActive(userId, sessionId);
    CartItem item = activeItem(session, itemId);
    item.update(merge(item.details(), command), Instant.now(clock));
    return views.assemble(session);
  }

  /** Removing an already removed line succeeds again, so a retried request is safe. */
  @Transactional
  public ShoppingSessionView remove(UUID userId, UUID sessionId, UUID itemId) {
    ShoppingSession session = sessions.lockActive(userId, sessionId);
    CartItem item =
        items
            .findByIdAndShoppingSessionId(itemId, session.getId())
            .orElseThrow(CartItemNotFoundException::new);
    if (item.isRemoved()) {
      return views.assemble(session);
    }
    if (!item.isActive()) {
      throw new CartItemNotFoundException();
    }
    item.remove(Instant.now(clock));
    return views.assemble(session);
  }

  /** Active lines of a session, in the order they were added. */
  @Transactional(readOnly = true)
  public List<CartItem> activeItems(UUID sessionId) {
    return items.findByShoppingSessionIdAndStatusOrderByAddedAtAscIdAsc(
        sessionId, CartItemStatus.ACTIVE);
  }

  /** Builds the details of a new line; shared with substitutions. */
  CartItemDetails resolve(UUID userId, ShoppingCommands.AddCartItem command) {
    if (command.sessionListItemId() != null) {
      throw new ShoppingListsNotSupportedException();
    }
    if (command.skuId() != null && command.barcode() != null) {
      throw new InvalidCartItemException("Send either skuId or barcode, not both.");
    }
    SkuView sku = null;
    if (command.skuId() != null) {
      sku = catalog.findActiveSku(command.skuId()).orElseThrow(SkuNotFoundException::new);
    } else if (command.barcode() != null) {
      Gtin gtin = InvalidGtinException.parse(command.barcode());
      sku = catalog.findActiveSkuByGtin(gtin).orElse(null);
      if (sku == null) {
        sku = createShopperSku(userId, gtin, command);
      }
    } else if (isBlank(command.name())) {
      throw new InvalidCartItemException("A manual item needs a name.");
    }

    PackageSpec content =
        command.packageContent() != null
            ? packageSpec(command.packageContent())
            : sku == null || sku.packageQuantity() == null
                ? PackageSpec.NONE
                : new PackageSpec(sku.packageQuantity(), units.require(sku.packageUnitCode()).id());
    Unit quantityUnit = units.require(command.unit());
    Unit priceUnit =
        command.priceUnit() == null ? quantityUnit : units.require(command.priceUnit());
    requireSameDimension(quantityUnit, priceUnit);
    return new CartItemDetails(
        sku == null ? null : sku.id(),
        firstPresent(command.name(), sku == null ? null : sku.name()),
        firstPresent(command.brand(), sku == null ? null : sku.brand()),
        firstPresent(command.variant(), sku == null ? null : sku.variant()),
        content.quantity(),
        content.unitId(),
        command.quantity(),
        quantityUnit.id(),
        command.priceAmount(),
        priceUnit.id());
  }

  private SkuView createShopperSku(UUID userId, Gtin gtin, ShoppingCommands.AddCartItem command) {
    if (isBlank(command.name())) {
      throw new InvalidCartItemException(
          "The barcode is not in the catalog; send the product name to register it.");
    }
    PackageSpec content =
        command.packageContent() == null ? PackageSpec.NONE : packageSpec(command.packageContent());
    UUID skuId =
        shopperSkus.findOrCreate(
            userId,
            gtin,
            new ShopperProductDraft(
                command.name().strip(),
                blankToNull(command.brand()),
                blankToNull(command.variant()),
                content.quantity(),
                content.unitId()));
    return catalog.findActiveSku(skuId).orElseThrow(SkuNotFoundException::new);
  }

  private CartItemDetails merge(CartItemDetails current, ShoppingCommands.UpdateCartItem command) {
    if (command.name() != null && command.name().isBlank()) {
      throw new InvalidCartItemException("The item name cannot be empty.");
    }
    PackageSpec content =
        command.packageContent() == null
            ? new PackageSpec(current.packageQuantity(), current.packageUnitId())
            : packageSpec(command.packageContent());
    Unit quantityUnit =
        command.unit() == null
            ? units.byId(current.quantityUnitId())
            : units.require(command.unit());
    Unit priceUnit =
        command.priceUnit() == null
            ? units.byId(current.priceUnitId())
            : units.require(command.priceUnit());
    requireSameDimension(quantityUnit, priceUnit);
    return new CartItemDetails(
        current.skuId(),
        command.name() == null ? current.name() : command.name().strip(),
        command.brand() == null ? current.brand() : blankToNull(command.brand()),
        command.variant() == null ? current.variant() : blankToNull(command.variant()),
        content.quantity(),
        content.unitId(),
        command.quantity() == null ? current.quantity() : command.quantity(),
        quantityUnit.id(),
        command.priceAmount() == null ? current.priceAmount() : command.priceAmount(),
        priceUnit.id());
  }

  private CartItem activeItem(ShoppingSession session, UUID itemId) {
    return items
        .findByIdAndShoppingSessionId(itemId, session.getId())
        .filter(CartItem::isActive)
        .orElseThrow(CartItemNotFoundException::new);
  }

  private PackageSpec packageSpec(ShoppingCommands.PackageContent content) {
    if (content.quantity() == null || content.unit() == null) {
      throw new InvalidCartItemException("Package content needs both quantity and unit.");
    }
    return new PackageSpec(content.quantity(), units.require(content.unit()).id());
  }

  private static void requireSameDimension(Unit quantityUnit, Unit priceUnit) {
    if (!quantityUnit.sameDimensionAs(priceUnit)) {
      throw new IncompatibleUnitsException(quantityUnit, priceUnit);
    }
  }

  private static String firstPresent(String requested, String fallback) {
    return isBlank(requested) ? blankToNull(fallback) : requested.strip();
  }

  private static String blankToNull(String value) {
    return isBlank(value) ? null : value.strip();
  }

  private static boolean isBlank(String value) {
    return value == null || value.isBlank();
  }

  private record PackageSpec(BigDecimal quantity, UUID unitId) {
    static final PackageSpec NONE = new PackageSpec(null, null);
  }
}
