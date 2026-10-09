package com.mercado.backend.history.application;

import com.mercado.backend.history.model.Purchase;
import com.mercado.backend.history.model.PurchaseLine;
import com.mercado.backend.measurement.application.MeasurementUnitCatalog;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class PurchaseViews {
  private final MeasurementUnitCatalog units;

  PurchaseView summary(Purchase purchase, int lineCount) {
    return view(purchase, lineCount, null);
  }

  PurchaseView detail(Purchase purchase, List<PurchaseLine> lines) {
    return view(purchase, lines.size(), lines.stream().map(this::line).toList());
  }

  private PurchaseView view(Purchase purchase, int lineCount, List<PurchaseView.Line> lines) {
    return new PurchaseView(
        purchase.getId(),
        purchase.getSourceSessionId(),
        purchase.getCompletedAt(),
        purchase.getCurrency(),
        purchase.getBudgetAmount(),
        purchase.getTotalAmount(),
        purchase.getBudgetAmount() == null
            ? null
            : purchase.getBudgetAmount().subtract(purchase.getTotalAmount()),
        lineCount,
        lines);
  }

  private PurchaseView.Line line(PurchaseLine line) {
    return new PurchaseView.Line(
        line.getSkuId(),
        line.getNameSnapshot(),
        line.getBrandSnapshot(),
        line.getVariantSnapshot(),
        line.getPackageQuantitySnapshot(),
        line.getPackageUnitIdSnapshot() == null
            ? null
            : units.byId(line.getPackageUnitIdSnapshot()).code(),
        line.getQuantity(),
        units.byId(line.getQuantityUnitId()).code(),
        line.getPriceAmount(),
        units.byId(line.getPriceBasisUnitId()).code(),
        line.getLineTotalAmount(),
        line.getCategoryNameSnapshot(),
        line.getCategoryPathSnapshot());
  }
}
