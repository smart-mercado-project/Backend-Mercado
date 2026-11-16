package com.mercado.backend.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.mercado.backend.catalog.application.CatalogQueryService;
import com.mercado.backend.catalog.application.SkuNotFoundException;
import com.mercado.backend.catalog.application.SkuView;
import com.mercado.backend.catalog.model.CatalogStatus;
import com.mercado.backend.catalog.model.ComparisonGroup;
import com.mercado.backend.catalog.model.SellingMode;
import com.mercado.backend.catalog.model.SkuComparisonMeasure;
import com.mercado.backend.catalog.repository.ComparisonGroupRepository;
import com.mercado.backend.catalog.repository.SkuComparisonMeasureRepository;
import com.mercado.backend.common.application.InvalidOperationException;
import com.mercado.backend.common.application.ResourceNotFoundException;
import com.mercado.backend.measurement.application.UnknownUnitException;
import com.mercado.backend.pricing.api.ComparisonApiMapper;
import com.mercado.backend.pricing.api.ComparisonDtos;
import com.mercado.backend.pricing.application.PriceObservationService;
import com.mercado.backend.pricing.application.ProductComparisonService;
import com.mercado.backend.pricing.application.ProductComparisonService.CompareCommand;
import com.mercado.backend.pricing.application.ProductComparisonView;
import com.mercado.backend.pricing.application.ProductComparisonView.ComparisonStatus;
import com.mercado.backend.pricing.model.PriceObservation;
import com.mercado.backend.pricing.repository.PriceObservationRepository;
import com.mercado.backend.shopping.repository.CartItemRepository;
import com.mercado.backend.shopping.repository.ShoppingSessionRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ProductComparisonTest {
  private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000099");
  private static final UUID KG_GROUP_ID = UUID.fromString("30000000-0000-0000-0000-000000000001");
  private static final UUID L_GROUP_ID = UUID.fromString("30000000-0000-0000-0000-000000000002");
  private static final UUID WASH_GROUP_ID = UUID.fromString("30000000-0000-0000-0000-000000000003");
  private static final Instant T1 = Instant.parse("2026-04-10T10:00:00Z");
  private static final Instant T2 = Instant.parse("2026-04-15T14:30:00Z");

  @Mock private CatalogQueryService catalog;
  @Mock private ComparisonGroupRepository comparisonGroups;
  @Mock private SkuComparisonMeasureRepository comparisonMeasures;
  @Mock private PriceObservationRepository priceObservations;
  @Mock private ShoppingSessionRepository shoppingSessions;
  @Mock private CartItemRepository cartItems;

  private ProductComparisonService comparisonService;
  private PriceObservationService observationService;
  private final ComparisonApiMapper mapper = new ComparisonApiMapper();

  @BeforeEach
  void setUp() {
    comparisonService =
        new ProductComparisonService(
            catalog, comparisonGroups, comparisonMeasures, priceObservations, Units.CATALOG);
    observationService =
        new PriceObservationService(
            catalog, priceObservations, Units.CATALOG, Clock.fixed(T2, ZoneOffset.UTC));
  }

  @Test
  void comparesMoreThanThreeProductsAcrossDifferentPackageSizesAndUsesLatestObservation() {
    SkuView coffee500g = sku("Café Pilão", "Pilão", "500", "G");
    SkuView coffee250g = sku("Café Melitta", "Melitta", "250", "G");
    SkuView coffee1kg = sku("Café 3 Corações", "3 Corações", "1", "KG");
    SkuView coffee2kg = sku("Café Baggio", "Baggio", "2000", "G");
    SkuView coffeeBulk = looseSku("Café em Grãos", "Especial", SellingMode.WEIGHT);

    givenActiveSkus(coffee500g, coffee250g, coffee1kg, coffee2kg, coffeeBulk);
    ComparisonGroup kgGroup =
        ComparisonGroup.create(KG_GROUP_ID, "Price per kilogram", Units.KG.id(), T1);
    when(comparisonGroups.findFirstByComparisonUnitIdAndActiveTrueOrderByCreatedAtAsc(
            Units.KG.id()))
        .thenReturn(Optional.of(kgGroup));
    when(comparisonMeasures.findBySkuIdIn(any())).thenReturn(List.of());

    // coffee500g has two observations; latest (T2: 13.90 -> 27.80/KG) must win over older (T1:
    // 12.00)
    PriceObservation latest500g =
        PriceObservation.recordedByShopper(
            coffee500g.id(),
            null,
            new BigDecimal("13.90"),
            BigDecimal.ONE,
            Units.PACKAGE.id(),
            USER_ID,
            T2);
    PriceObservation older500g =
        PriceObservation.recordedByShopper(
            coffee500g.id(),
            null,
            new BigDecimal("12.00"),
            BigDecimal.ONE,
            Units.PACKAGE.id(),
            USER_ID,
            T1);
    PriceObservation obs250g =
        PriceObservation.recordedByShopper(
            coffee250g.id(),
            null,
            new BigDecimal("8.50"),
            BigDecimal.ONE,
            Units.PACKAGE.id(),
            USER_ID,
            T1);
    PriceObservation obs1kg =
        PriceObservation.recordedByShopper(
            coffee1kg.id(),
            null,
            new BigDecimal("25.00"),
            BigDecimal.ONE,
            Units.PACKAGE.id(),
            USER_ID,
            T2);
    PriceObservation obs2kg =
        PriceObservation.recordedByShopper(
            coffee2kg.id(),
            null,
            new BigDecimal("48.00"),
            BigDecimal.ONE,
            Units.PACKAGE.id(),
            USER_ID,
            T2);
    PriceObservation obsBulk =
        PriceObservation.recordedByShopper(
            coffeeBulk.id(),
            null,
            new BigDecimal("15.00"),
            new BigDecimal("500"),
            Units.G.id(),
            USER_ID,
            T2);

    when(priceObservations.findByCreatedByUserIdAndSkuIdInOrderByObservedAtDescCreatedAtDesc(
            eq(USER_ID), any()))
        .thenReturn(List.of(latest500g, older500g, obs250g, obs1kg, obs2kg, obsBulk));

    List<UUID> fiveSkus =
        List.of(coffee500g.id(), coffee250g.id(), coffee1kg.id(), coffee2kg.id(), coffeeBulk.id());
    ProductComparisonView result =
        comparisonService.compare(USER_ID, new CompareCommand(fiveSkus, null, null, null));

    assertThat(result.comparisonGroupId()).isEqualTo(KG_GROUP_ID);
    assertThat(result.comparisonGroupName()).isEqualTo("Price per kilogram");
    assertThat(result.comparisonUnitCode()).isEqualTo("KG");
    assertThat(result.referenceSkuId()).isEqualTo(coffee500g.id());
    assertThat(result.referenceNormalizedPrice().amount()).isEqualByComparingTo("27.80");
    assertThat(result.items()).hasSize(5);

    ComparisonDtos.ComparisonResponse dto = mapper.toResponse(result);
    assertThat(dto.items()).hasSize(5);

    // 1. Reference: 500g @ 13.90 -> 27.80/KG
    var item0 = dto.items().get(0);
    assertThat(item0.skuId()).isEqualTo(coffee500g.id());
    assertThat(item0.reference()).isTrue();
    assertThat(item0.status()).isEqualTo("COMPARABLE");
    assertThat(item0.observedPrice().amount()).isEqualTo("13.90");
    assertThat(item0.observedPrice().observedAt()).isEqualTo(T2);
    assertThat(item0.normalizedPrice().amount()).isEqualTo("27.80");
    assertThat(item0.normalizedPrice().unit()).isEqualTo("KG");
    assertThat(item0.differenceAmount()).isEqualTo("0.00");
    assertThat(item0.savingsAmount()).isEqualTo("0.00");

    // 2. 250g @ 8.50 -> 34.00/KG (+6.20 difference, 0.00 savings)
    var item1 = dto.items().get(1);
    assertThat(item1.skuId()).isEqualTo(coffee250g.id());
    assertThat(item1.reference()).isFalse();
    assertThat(item1.observedPrice().amount()).isEqualTo("8.50");
    assertThat(item1.observedPrice().observedAt()).isEqualTo(T1);
    assertThat(item1.normalizedPrice().amount()).isEqualTo("34.00");
    assertThat(item1.differenceAmount()).isEqualTo("6.20");
    assertThat(item1.savingsAmount()).isEqualTo("0.00");

    // 3. 1kg @ 25.00 -> 25.00/KG (-2.80 difference, 2.80 savings)
    var item2 = dto.items().get(2);
    assertThat(item2.skuId()).isEqualTo(coffee1kg.id());
    assertThat(item2.normalizedPrice().amount()).isEqualTo("25.00");
    assertThat(item2.differenceAmount()).isEqualTo("-2.80");
    assertThat(item2.savingsAmount()).isEqualTo("2.80");

    // 4. 2000g @ 48.00 -> 24.00/KG (-3.80 difference, 3.80 savings)
    var item3 = dto.items().get(3);
    assertThat(item3.skuId()).isEqualTo(coffee2kg.id());
    assertThat(item3.normalizedPrice().amount()).isEqualTo("24.00");
    assertThat(item3.differenceAmount()).isEqualTo("-3.80");
    assertThat(item3.savingsAmount()).isEqualTo("3.80");

    // 5. Bulk 500g @ 15.00 -> 30.00/KG (+2.20 difference, 0.00 savings)
    var item4 = dto.items().get(4);
    assertThat(item4.skuId()).isEqualTo(coffeeBulk.id());
    assertThat(item4.observedPrice().basisQuantity()).isEqualTo("500");
    assertThat(item4.observedPrice().unit()).isEqualTo("G");
    assertThat(item4.normalizedPrice().amount()).isEqualTo("30.00");
    assertThat(item4.differenceAmount()).isEqualTo("2.20");
    assertThat(item4.savingsAmount()).isEqualTo("0.00");

    // Verify comparison is strictly read-only with respect to the basket and observations
    verifyNoInteractions(shoppingSessions, cartItems);
    verify(priceObservations, never()).save(any());
  }

  @Test
  void handlesMissingObservationsAndIncompatibleUnitsExplicitly() {
    SkuView coffee500g = sku("Café Pilão", "Pilão", "500", "G");
    SkuView coffeeUnobserved = sku("Café Caboclo", "Caboclo", "500", "G");
    SkuView soda2LObserved = sku("Guaraná Antarctica", "Antarctica", "2", "L");
    SkuView soda350mlUnobserved = sku("Coca-Cola Lata", "Coca-Cola", "350", "ML");
    SkuView broomUnit = looseSku("Vassoura", "Bettanin", SellingMode.UNIT);

    givenActiveSkus(coffee500g, coffeeUnobserved, soda2LObserved, soda350mlUnobserved, broomUnit);
    when(comparisonGroups.findFirstByComparisonUnitIdAndActiveTrueOrderByCreatedAtAsc(
            Units.KG.id()))
        .thenReturn(
            Optional.of(
                ComparisonGroup.create(KG_GROUP_ID, "Price per kilogram", Units.KG.id(), T1)));
    when(comparisonMeasures.findBySkuIdIn(any())).thenReturn(List.of());

    PriceObservation obsCoffee =
        PriceObservation.recordedByShopper(
            coffee500g.id(),
            null,
            new BigDecimal("13.90"),
            BigDecimal.ONE,
            Units.PACKAGE.id(),
            USER_ID,
            T2);
    PriceObservation obsSoda =
        PriceObservation.recordedByShopper(
            soda2LObserved.id(),
            null,
            new BigDecimal("9.98"),
            BigDecimal.ONE,
            Units.PACKAGE.id(),
            USER_ID,
            T1);
    PriceObservation obsBroom =
        PriceObservation.recordedByShopper(
            broomUnit.id(),
            null,
            new BigDecimal("19.90"),
            BigDecimal.ONE,
            Units.UNIT.id(),
            USER_ID,
            T1);

    when(priceObservations.findByCreatedByUserIdAndSkuIdInOrderByObservedAtDescCreatedAtDesc(
            eq(USER_ID), any()))
        .thenReturn(List.of(obsCoffee, obsSoda, obsBroom));

    ProductComparisonView view =
        comparisonService.compare(
            USER_ID,
            new CompareCommand(
                List.of(
                    coffee500g.id(),
                    coffeeUnobserved.id(),
                    soda2LObserved.id(),
                    soda350mlUnobserved.id(),
                    broomUnit.id()),
                coffee500g.id(),
                null,
                null));

    assertThat(view.comparisonUnitCode()).isEqualTo("KG");
    assertThat(view.items()).hasSize(5);

    // 0: Comparable reference
    assertThat(view.items().get(0).status()).isEqualTo(ComparisonStatus.COMPARABLE);
    assertThat(view.items().get(0).normalizedPrice().amount()).isEqualByComparingTo("27.80");

    // 1: Compatible unit (G), but no observation recorded
    var missing = view.items().get(1);
    assertThat(missing.skuId()).isEqualTo(coffeeUnobserved.id());
    assertThat(missing.status()).isEqualTo(ComparisonStatus.MISSING_OBSERVATION);
    assertThat(missing.message()).isNotBlank();
    assertThat(missing.observedPrice()).isNull();
    assertThat(missing.normalizedPrice()).isNull();
    assertThat(missing.differenceAmount()).isNull();
    assertThat(missing.savingsAmount()).isNull();

    // 2: Incompatible unit (2 L in KG comparison) WITH an observation -> preserves observedPrice
    var incompatibleObserved = view.items().get(2);
    assertThat(incompatibleObserved.skuId()).isEqualTo(soda2LObserved.id());
    assertThat(incompatibleObserved.status()).isEqualTo(ComparisonStatus.INCOMPATIBLE_UNIT);
    assertThat(incompatibleObserved.message()).isNotBlank();
    assertThat(incompatibleObserved.observedPrice()).isNotNull();
    assertThat(incompatibleObserved.observedPrice().amount()).isEqualByComparingTo("9.98");
    assertThat(incompatibleObserved.observedPrice().observedAt()).isEqualTo(T1);
    assertThat(incompatibleObserved.normalizedPrice()).isNull();
    assertThat(incompatibleObserved.differenceAmount()).isNull();
    assertThat(incompatibleObserved.savingsAmount()).isNull();

    // 3: Incompatible unit (350 ML in KG comparison) even without observation
    var incompatibleUnobserved = view.items().get(3);
    assertThat(incompatibleUnobserved.skuId()).isEqualTo(soda350mlUnobserved.id());
    assertThat(incompatibleUnobserved.status()).isEqualTo(ComparisonStatus.INCOMPATIBLE_UNIT);
    assertThat(incompatibleUnobserved.normalizedPrice()).isNull();

    // 4: UNIT-only item with observation in KG comparison -> INCOMPATIBLE_UNIT
    var incompatibleUnitItem = view.items().get(4);
    assertThat(incompatibleUnitItem.skuId()).isEqualTo(broomUnit.id());
    assertThat(incompatibleUnitItem.status()).isEqualTo(ComparisonStatus.INCOMPATIBLE_UNIT);
    assertThat(incompatibleUnitItem.observedPrice().amount()).isEqualByComparingTo("19.90");
    assertThat(incompatibleUnitItem.normalizedPrice()).isNull();
  }

  @Test
  void comparesCountedPackagesPerUnit() {
    SkuView dozen = sku("Ovos brancos", "Mantiqueira", "12", "UNIT");
    SkuView tray = sku("Ovos brancos", "Granja", "30", "UNIT");

    givenActiveSkus(dozen, tray);
    when(priceObservations.findByCreatedByUserIdAndSkuIdInOrderByObservedAtDescCreatedAtDesc(
            eq(USER_ID), any()))
        .thenReturn(
            List.of(
                PriceObservation.recordedByShopper(
                    dozen.id(),
                    null,
                    new BigDecimal("14.40"),
                    BigDecimal.ONE,
                    Units.PACKAGE.id(),
                    USER_ID,
                    T2),
                PriceObservation.recordedByShopper(
                    tray.id(),
                    null,
                    new BigDecimal("29.90"),
                    BigDecimal.ONE,
                    Units.PACKAGE.id(),
                    USER_ID,
                    T2)));

    ProductComparisonView view =
        comparisonService.compare(
            USER_ID, new CompareCommand(List.of(dozen.id(), tray.id()), dozen.id(), null, null));

    assertThat(view.comparisonUnitCode()).isEqualTo("UNIT");
    assertThat(view.items().get(0).status()).isEqualTo(ComparisonStatus.COMPARABLE);
    assertThat(view.items().get(0).normalizedPrice().amount()).isEqualByComparingTo("1.20");
    assertThat(view.items().get(1).status()).isEqualTo(ComparisonStatus.COMPARABLE);
    assertThat(view.items().get(1).normalizedPrice().amount()).isEqualByComparingTo("1.00");
  }

  @Test
  void normalizesUsingExplicitSkuComparisonMeasuresInCustomGroup() {
    SkuView liquidDetergent = sku("Lava Roupas Líquido", "Omo", "2", "L");
    SkuView powderDetergent = sku("Lava Roupas em Pó", "Tixan", "1000", "G");
    SkuView soapBar = sku("Sabão em Barra", "Ypê", "500", "G");

    givenActiveSkus(liquidDetergent, powderDetergent, soapBar);
    ComparisonGroup washGroup =
        ComparisonGroup.create(WASH_GROUP_ID, "Price per wash", Units.WASH.id(), T1);
    when(comparisonGroups.findByIdAndActiveTrue(WASH_GROUP_ID)).thenReturn(Optional.of(washGroup));

    SkuComparisonMeasure liquidMeasure =
        SkuComparisonMeasure.declare(
            liquidDetergent.id(),
            WASH_GROUP_ID,
            BigDecimal.ONE,
            Units.PACKAGE.id(),
            new BigDecimal("20"),
            Units.WASH.id());
    SkuComparisonMeasure powderMeasure =
        SkuComparisonMeasure.declare(
            powderDetergent.id(),
            WASH_GROUP_ID,
            new BigDecimal("1000"),
            Units.G.id(),
            new BigDecimal("25"),
            Units.WASH.id());
    when(comparisonMeasures.findBySkuIdIn(any())).thenReturn(List.of(liquidMeasure, powderMeasure));

    PriceObservation obsLiquid =
        PriceObservation.recordedByShopper(
            liquidDetergent.id(),
            null,
            new BigDecimal("24.00"),
            BigDecimal.ONE,
            Units.PACKAGE.id(),
            USER_ID,
            T2);
    PriceObservation obsPowder =
        PriceObservation.recordedByShopper(
            powderDetergent.id(),
            null,
            new BigDecimal("20.00"),
            BigDecimal.ONE,
            Units.PACKAGE.id(),
            USER_ID,
            T2);
    PriceObservation obsSoap =
        PriceObservation.recordedByShopper(
            soapBar.id(),
            null,
            new BigDecimal("10.00"),
            BigDecimal.ONE,
            Units.PACKAGE.id(),
            USER_ID,
            T2);

    when(priceObservations.findByCreatedByUserIdAndSkuIdInOrderByObservedAtDescCreatedAtDesc(
            eq(USER_ID), any()))
        .thenReturn(List.of(obsLiquid, obsPowder, obsSoap));

    ProductComparisonView view =
        comparisonService.compare(
            USER_ID,
            new CompareCommand(
                List.of(liquidDetergent.id(), powderDetergent.id(), soapBar.id()),
                liquidDetergent.id(),
                WASH_GROUP_ID,
                null));

    assertThat(view.comparisonGroupId()).isEqualTo(WASH_GROUP_ID);
    assertThat(view.comparisonUnitCode()).isEqualTo("WASH");
    // Liquid: 24.00 / 20 washes = 1.20 / WASH (reference)
    assertThat(view.items().get(0).status()).isEqualTo(ComparisonStatus.COMPARABLE);
    assertThat(view.items().get(0).normalizedPrice().amount()).isEqualByComparingTo("1.20");
    assertThat(view.items().get(0).differenceAmount()).isEqualByComparingTo("0.00");
    assertThat(view.items().get(0).savingsAmount()).isEqualByComparingTo("0.00");

    // Powder: 20.00 / 25 washes = 0.80 / WASH (-0.40 difference, 0.40 savings)
    assertThat(view.items().get(1).status()).isEqualTo(ComparisonStatus.COMPARABLE);
    assertThat(view.items().get(1).normalizedPrice().amount()).isEqualByComparingTo("0.80");
    assertThat(view.items().get(1).differenceAmount()).isEqualByComparingTo("-0.40");
    assertThat(view.items().get(1).savingsAmount()).isEqualByComparingTo("0.40");

    // Soap bar has no measure in WASH group -> INCOMPATIBLE_UNIT
    assertThat(view.items().get(2).status()).isEqualTo(ComparisonStatus.INCOMPATIBLE_UNIT);
    assertThat(view.items().get(2).normalizedPrice()).isNull();
  }

  @Test
  void validatesComparisonInputsAndReferences() {
    UUID skuId = UUID.randomUUID();
    UUID otherSkuId = UUID.randomUUID();

    assertThatThrownBy(
            () ->
                comparisonService.compare(USER_ID, new CompareCommand(List.of(), null, null, null)))
        .isInstanceOf(InvalidOperationException.class)
        .satisfies(
            ex ->
                assertThat(((InvalidOperationException) ex).code())
                    .isEqualTo("INVALID_COMPARISON"));

    assertThatThrownBy(
            () ->
                comparisonService.compare(
                    USER_ID, new CompareCommand(List.of(skuId), otherSkuId, null, null)))
        .isInstanceOf(InvalidOperationException.class)
        .satisfies(
            ex ->
                assertThat(((InvalidOperationException) ex).code())
                    .isEqualTo("INVALID_COMPARISON_REFERENCE"));

    when(catalog.findActiveSkus(any())).thenReturn(Map.of());
    assertThatThrownBy(
            () ->
                comparisonService.compare(
                    USER_ID, new CompareCommand(List.of(skuId), null, null, null)))
        .isInstanceOf(SkuNotFoundException.class);

    SkuView coffee = sku("Café", "Marca", "500", "G");
    givenActiveSkus(coffee);
    when(priceObservations.findByCreatedByUserIdAndSkuIdInOrderByObservedAtDescCreatedAtDesc(
            eq(USER_ID), any()))
        .thenReturn(List.of());
    when(comparisonMeasures.findBySkuIdIn(any())).thenReturn(List.of());

    UUID unknownGroupId = UUID.randomUUID();
    when(comparisonGroups.findByIdAndActiveTrue(unknownGroupId)).thenReturn(Optional.empty());
    assertThatThrownBy(
            () ->
                comparisonService.compare(
                    USER_ID, new CompareCommand(List.of(coffee.id()), null, unknownGroupId, null)))
        .isInstanceOf(ResourceNotFoundException.class)
        .satisfies(
            ex ->
                assertThat(((ResourceNotFoundException) ex).code())
                    .isEqualTo("COMPARISON_GROUP_NOT_FOUND"));

    ComparisonGroup lGroup =
        ComparisonGroup.create(L_GROUP_ID, "Price per litre", Units.L.id(), T1);
    when(comparisonGroups.findByIdAndActiveTrue(L_GROUP_ID)).thenReturn(Optional.of(lGroup));
    assertThatThrownBy(
            () ->
                comparisonService.compare(
                    USER_ID, new CompareCommand(List.of(coffee.id()), null, L_GROUP_ID, "KG")))
        .isInstanceOf(InvalidOperationException.class)
        .satisfies(
            ex ->
                assertThat(((InvalidOperationException) ex).code())
                    .isEqualTo("COMPARISON_UNIT_MISMATCH"));

    assertThatThrownBy(
            () ->
                comparisonService.compare(
                    USER_ID, new CompareCommand(List.of(coffee.id()), null, null, "INVALID_UNIT")))
        .isInstanceOf(UnknownUnitException.class);
  }

  @Test
  void recordsAndListsPrivatePriceObservationsWithoutTouchingBasket() {
    SkuView coffee = sku("Café Pilão", "Pilão", "500", "G");
    when(catalog.findActiveSku(coffee.id())).thenReturn(Optional.of(coffee));
    when(priceObservations.save(any(PriceObservation.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    PriceObservationService.ObservationView recorded =
        observationService.record(
            USER_ID,
            new PriceObservationService.RecordCommand(
                coffee.id(), new BigDecimal("14.90"), null, null, null));

    assertThat(recorded.skuId()).isEqualTo(coffee.id());
    assertThat(recorded.amount()).isEqualByComparingTo("14.90");
    assertThat(recorded.basisQuantity()).isEqualByComparingTo("1");
    assertThat(recorded.unitCode()).isEqualTo("PACKAGE");
    assertThat(recorded.observedAt()).isEqualTo(T2);
    verifyNoInteractions(shoppingSessions, cartItems);
  }

  private void givenActiveSkus(SkuView... skus) {
    Map<UUID, SkuView> map = new LinkedHashMap<>();
    for (SkuView sku : skus) {
      map.put(sku.id(), sku);
    }
    when(catalog.findActiveSkus(any())).thenReturn(map);
  }

  private static SkuView sku(String name, String brand, String quantity, String unitCode) {
    return new SkuView(
        UUID.randomUUID(),
        name,
        brand,
        null,
        new BigDecimal(quantity),
        unitCode,
        SellingMode.FIXED_PACKAGE,
        null,
        null,
        CatalogStatus.CANONICAL,
        null,
        false);
  }

  private static SkuView looseSku(String name, String brand, SellingMode mode) {
    return new SkuView(
        UUID.randomUUID(),
        name,
        brand,
        null,
        null,
        null,
        mode,
        null,
        null,
        CatalogStatus.CANONICAL,
        null,
        false);
  }
}
