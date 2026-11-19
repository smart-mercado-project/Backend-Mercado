package com.mercado.backend.shopping.application;

import com.mercado.backend.capture.application.CaptureEventService;
import com.mercado.backend.capture.application.ProduceCatalogService;
import com.mercado.backend.capture.application.ProduceItemView;
import com.mercado.backend.capture.application.UnknownProduceItemException;
import com.mercado.backend.catalog.application.CatalogQueryService;
import com.mercado.backend.catalog.application.InvalidGtinException;
import com.mercado.backend.catalog.application.SkuNotFoundException;
import com.mercado.backend.catalog.application.SkuView;
import com.mercado.backend.catalog.model.Gtin;
import com.mercado.backend.measurement.application.IncompatibleUnitsException;
import com.mercado.backend.measurement.application.MeasurementUnitCatalog;
import com.mercado.backend.measurement.application.Unit;
import com.mercado.backend.shopping.model.CartItem;
import com.mercado.backend.shopping.model.CartItemDetails;
import com.mercado.backend.shopping.model.CartItemStatus;
import com.mercado.backend.shopping.model.EntryMethod;
import com.mercado.backend.shopping.model.ShoppingSession;
import com.mercado.backend.shopping.repository.CartItemRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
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
  private final MeasurementUnitCatalog units;
  private final ChecklistService checklist;
  private final ProduceCatalogService produceCatalog;
  private final CaptureEventService captureEvents;
  private final Clock clock;

  /**
   * Adds a line. A client-chosen ID already used in this session returns the session unchanged,
   * even after the trip ended: the first write wins. The check runs under the session lock, so
   * concurrent retries create one line.
   */
  @Transactional
  public ShoppingSessionWrite add(
      UUID userId, UUID sessionId, ShoppingCommands.AddCartItem command) {
    ShoppingSession session = sessions.lock(userId, sessionId);
    if (command.id() != null) {
      Optional<CartItem> existing = items.findById(command.id());
      if (existing.isPresent()) {
        if (!existing.get().getShoppingSessionId().equals(session.getId())) {
          throw new ClientIdConflictException();
        }
        return new ShoppingSessionWrite(views.assemble(session), false);
      }
    }
    if (!session.isActive()) {
      throw new ShoppingSessionNotActiveException();
    }
    if (command.sessionListItemId() != null)
      checklist.requireLinkable(sessionId, command.sessionListItemId());
    NewLine line = resolveLine(command);
    items.save(
        CartItem.create(
            command.id(),
            session.getId(),
            command.sessionListItemId(),
            line.details(),
            line.produceItemId(),
            command.entryMethodOrDefault(),
            command.priceSourceOrDefault(),
            Instant.now(clock)));

    session.touch(Instant.now(clock));

    recordCapture(command, line);
    return new ShoppingSessionWrite(views.assemble(session), true);
  }

  @Transactional
  public ShoppingSessionView update(
      UUID userId, UUID sessionId, UUID itemId, ShoppingCommands.UpdateCartItem command) {
    ShoppingSession session = sessions.lockActive(userId, sessionId);
    CartItem item = activeItem(session, itemId);
    ProduceItemView produce = null;
    if (command.produceSlug() != null) {
      if (item.getSkuId() != null) {
        throw new InvalidCartItemException("A catalog line cannot be named after a produce item.");
      }
      produce = produce(command.produceSlug());
    }
    ShoppingCommands.UpdateCartItem effective =
        produce != null && command.name() == null ? withName(command, produce.name()) : command;
    Instant now = Instant.now(clock);
    item.update(merge(item.details(), effective), command.priceSource(), now);
    if (produce != null) {
      item.nameProduce(produce.id(), now);
    }
    return views.assemble(session);
  }

  @Transactional
  public ShoppingSessionView link(UUID userId, UUID sessionId, UUID itemId, UUID checklistItemId) {
    ShoppingSession session = sessions.lockActive(userId, sessionId);
    CartItem item = activeItem(session, itemId);
    if (checklistItemId != null) checklist.requireLinkable(sessionId, checklistItemId);
    item.link(checklistItemId, Instant.now(clock));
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

  /** A new line's details and the produce item it names, if any. */
  record NewLine(CartItemDetails details, UUID produceItemId) {}

  /** Builds a new line; shared with substitutions. A produce item supplies the default name. */
  NewLine resolveLine(ShoppingCommands.AddCartItem command) {
    // Without a produceSlug the shopper rejected the suggestion: the event keeps no chosen item.
    if (command.captureFeedback() != null && command.entryMethod() != EntryMethod.PRODUCE_CAMERA) {
      throw new InvalidCartItemException(
          "captureFeedback is only accepted with entryMethod PRODUCE_CAMERA.");
    }
    if (command.produceSlug() == null) {
      return new NewLine(resolve(command, command.name()), null);
    }
    if (command.skuId() != null || command.barcode() != null) {
      throw new InvalidCartItemException(
          "Send either a catalog product or a produce item, not both.");
    }
    ProduceItemView produce = produce(command.produceSlug());
    String name = isBlank(command.name()) ? produce.name() : command.name();
    return new NewLine(resolve(command, name), produce.id());
  }

  /** Records what the produce model answered for a saved line; shared with substitutions. */
  void recordCapture(ShoppingCommands.AddCartItem command, NewLine line) {
    if (command.captureFeedback() != null) {
      captureEvents.record(command.captureFeedback(), line.produceItemId());
    }
  }

  private ProduceItemView produce(String slug) {
    return produceCatalog.findActive(slug).orElseThrow(UnknownProduceItemException::new);
  }

  private static ShoppingCommands.UpdateCartItem withName(
      ShoppingCommands.UpdateCartItem command, String name) {
    return new ShoppingCommands.UpdateCartItem(
        name,
        command.brand(),
        command.variant(),
        command.packageContent(),
        command.quantity(),
        command.unit(),
        command.priceAmount(),
        command.priceUnit(),
        command.priceSource(),
        command.produceSlug());
  }

  private CartItemDetails resolve(ShoppingCommands.AddCartItem command, String name) {
    if (command.skuId() != null && command.barcode() != null) {
      throw new InvalidCartItemException("Send either skuId or barcode, not both.");
    }
    SkuView sku = null;
    if (command.skuId() != null) {
      sku = catalog.findActiveSku(command.skuId()).orElseThrow(SkuNotFoundException::new);
    } else if (command.barcode() != null) {
      Gtin gtin = InvalidGtinException.parse(command.barcode());
      sku = catalog.findActiveSkuByGtin(gtin).orElse(null);
    }

    if (sku == null && isBlank(name)) {
      throw new InvalidCartItemException("A manual item needs a name.");
    }
    if (sku != null) {
      requireMatchingCatalogIdentity(command, sku);
    }
    PackageSpec content =
        sku != null
            ? catalogPackage(sku)
            : command.packageContent() == null
                ? PackageSpec.NONE
                : packageSpec(command.packageContent());
    Unit quantityUnit = units.require(command.unit());
    Unit priceUnit =
        command.priceUnit() == null ? quantityUnit : units.require(command.priceUnit());
    requireSameDimension(quantityUnit, priceUnit);
    return new CartItemDetails(
        sku == null ? null : sku.id(),
        sku == null ? name.strip() : sku.name(),
        sku == null ? blankToNull(command.brand()) : sku.brand(),
        sku == null ? blankToNull(command.variant()) : sku.variant(),
        content.quantity(),
        content.unitId(),
        command.quantity(),
        quantityUnit.id(),
        command.priceAmount(),
        priceUnit.id());
  }

  private void requireMatchingCatalogIdentity(ShoppingCommands.AddCartItem command, SkuView sku) {
    if (conflicts(command.name(), sku.name())
        || conflicts(command.brand(), sku.brand())
        || conflicts(command.variant(), sku.variant())) {
      throw CatalogIdentityException.mismatch();
    }
    if (command.packageContent() != null) {
      PackageSpec requested = packageSpec(command.packageContent());
      PackageSpec expected = catalogPackage(sku);
      if (expected.quantity() == null
          || requested.quantity().compareTo(expected.quantity()) != 0
          || !requested.unitId().equals(expected.unitId())) {
        throw CatalogIdentityException.mismatch();
      }
    }
  }

  private PackageSpec catalogPackage(SkuView sku) {
    return sku.packageQuantity() == null
        ? PackageSpec.NONE
        : new PackageSpec(sku.packageQuantity(), units.require(sku.packageUnitCode()).id());
  }

  private static boolean conflicts(String requested, String catalogValue) {
    return requested != null && !Objects.equals(blankToNull(requested), catalogValue);
  }

  private CartItemDetails merge(CartItemDetails current, ShoppingCommands.UpdateCartItem command) {
    if (current.skuId() != null
        && (command.name() != null
            || command.brand() != null
            || command.variant() != null
            || command.packageContent() != null)) {
      throw CatalogIdentityException.readOnly();
    }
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
