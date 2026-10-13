package com.mercado.backend.history.application;

import com.mercado.backend.history.model.Purchase;
import com.mercado.backend.history.model.PurchaseLine;
import com.mercado.backend.measurement.application.MeasurementUnitCatalog;
import com.mercado.backend.shopping.repository.SessionListItemRepository;
import com.mercado.backend.shopping.repository.ShoppingSessionRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class PurchaseViews {
  private final MeasurementUnitCatalog units;
  private final SessionListItemRepository checklist;
  private final ShoppingSessionRepository sessions;

  PurchaseView summary(Purchase purchase, int lineCount) {
    var session = sessions.findById(purchase.getSourceSessionId()).orElseThrow();
    return view(
        purchase,
        lineCount,
        null,
        session.getShoppingListId(),
        session.getShoppingListNameSnapshot(),
        null);
  }

  PurchaseView detail(Purchase purchase, List<PurchaseLine> lines) {
    var session = sessions.findById(purchase.getSourceSessionId()).orElseThrow();
    var checklistItems =
        checklist.findByShoppingSessionIdOrderByPositionIndexSnapshotAscIdAsc(session.getId());
    return view(
        purchase,
        lines.size(),
        lines.stream().map(this::line).toList(),
        session.getShoppingListId(),
        session.getShoppingListNameSnapshot(),
        checklistItems.stream()
            .map(
                item ->
                    new PurchaseView.ChecklistItem(
                        item.getId(),
                        item.getShoppingListItemId(),
                        item.getSkuIdSnapshot(),
                        item.getNameSnapshot(),
                        item.getBrandSnapshot(),
                        item.getVariantSnapshot(),
                        item.getPackageQuantitySnapshot(),
                        item.getPackageUnitIdSnapshot() == null
                            ? null
                            : units.byId(item.getPackageUnitIdSnapshot()).code(),
                        item.getPlannedQuantitySnapshot(),
                        item.getPlannedUnitIdSnapshot() == null
                            ? null
                            : units.byId(item.getPlannedUnitIdSnapshot()).code(),
                        item.getPositionIndexSnapshot(),
                        item.getChecklistStatus().name(),
                        lines.stream()
                            .filter(line -> item.getId().equals(line.getSessionListItemId()))
                            .map(PurchaseLine::getId)
                            .toList()))
            .toList());
  }

  private PurchaseView view(
      Purchase purchase,
      int lineCount,
      List<PurchaseView.Line> lines,
      java.util.UUID shoppingListId,
      String shoppingListName,
      List<PurchaseView.ChecklistItem> checklist) {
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
        lines,
        shoppingListId,
        shoppingListName,
        checklist);
  }

  private PurchaseView.Line line(PurchaseLine line) {
    return new PurchaseView.Line(
        line.getId(),
        line.getSessionListItemId(),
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
