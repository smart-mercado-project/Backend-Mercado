package com.mercado.backend.pricing.api;

import com.mercado.backend.common.api.Decimals;
import com.mercado.backend.pricing.application.PriceObservationService;
import com.mercado.backend.pricing.application.ProductComparisonService;
import com.mercado.backend.pricing.application.ProductComparisonView;
import org.springframework.stereotype.Component;

@Component
public class ComparisonApiMapper {
  public ProductComparisonService.CompareCommand toCommand(
      ComparisonDtos.CompareProductsRequest request) {
    return new ProductComparisonService.CompareCommand(
        request.skuIds(),
        request.referenceSkuId(),
        request.comparisonGroupId(),
        request.comparisonUnit());
  }

  public ComparisonDtos.ComparisonResponse toResponse(ProductComparisonView view) {
    return new ComparisonDtos.ComparisonResponse(
        view.comparisonGroupId(),
        view.comparisonGroupName(),
        view.comparisonUnitCode(),
        view.referenceSkuId(),
        toResponse(view.referenceNormalizedPrice()),
        view.items().stream().map(this::toResponse).toList());
  }

  public ComparisonDtos.ComparisonItemResponse toResponse(ProductComparisonView.ItemView item) {
    return new ComparisonDtos.ComparisonItemResponse(
        item.skuId(),
        item.name(),
        item.brand(),
        item.variant(),
        item.packageQuantity() == null
            ? null
            : new ComparisonDtos.QuantityResponse(
                Decimals.quantity(item.packageQuantity()), item.packageUnitCode()),
        item.reference(),
        item.status().name(),
        item.message(),
        toResponse(item.observedPrice()),
        toResponse(item.normalizedPrice()),
        Decimals.money(item.differenceAmount()),
        Decimals.money(item.savingsAmount()));
  }

  public ComparisonDtos.ObservedPriceResponse toResponse(
      ProductComparisonView.ObservedPriceView observed) {
    return observed == null
        ? null
        : new ComparisonDtos.ObservedPriceResponse(
            Decimals.money(observed.amount()),
            Decimals.quantity(observed.basisQuantity()),
            observed.unitCode(),
            observed.observedAt());
  }

  public ComparisonDtos.NormalizedPriceResponse toResponse(
      ProductComparisonView.NormalizedPriceView normalized) {
    return normalized == null
        ? null
        : new ComparisonDtos.NormalizedPriceResponse(
            Decimals.money(normalized.amount()), normalized.unitCode());
  }

  public ComparisonDtos.ComparisonGroupResponse toResponse(
      ProductComparisonView.ComparisonGroupView group) {
    return new ComparisonDtos.ComparisonGroupResponse(group.id(), group.name(), group.unitCode());
  }

  public PriceObservationService.RecordCommand toCommand(
      ComparisonDtos.RecordPriceObservationRequest request) {
    return new PriceObservationService.RecordCommand(
        request.skuId(),
        request.amount(),
        request.basisQuantity(),
        request.unit(),
        request.observedAt());
  }

  public ComparisonDtos.PriceObservationResponse toResponse(
      PriceObservationService.ObservationView view) {
    return new ComparisonDtos.PriceObservationResponse(
        view.id(),
        view.skuId(),
        Decimals.money(view.amount()),
        Decimals.quantity(view.basisQuantity()),
        view.unitCode(),
        view.observedAt(),
        view.source());
  }
}
