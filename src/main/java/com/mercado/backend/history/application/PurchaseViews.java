package com.mercado.backend.history.application;

import com.mercado.backend.history.model.Purchase;
import com.mercado.backend.history.model.PurchaseLine;
import com.mercado.backend.measurement.application.MeasurementUnitCatalog;
import com.mercado.backend.shopping.model.ShoppingSession;
import com.mercado.backend.shopping.repository.SessionListItemRepository;
import com.mercado.backend.shopping.repository.ShoppingSessionRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PurchaseViews {
  private final MeasurementUnitCatalog units;
  private final SessionListItemRepository checklist;
  private final ShoppingSessionRepository sessions;

  public PurchaseView summary(
      Purchase purchase, List<PurchaseLine> lines, ShoppingSession session) {
    ShoppingSession resolvedSession =
        session != null ? session : sessions.findById(purchase.getSourceSessionId()).orElseThrow();
    return view(
        purchase,
        lines,
        null,
        resolvedSession.getShoppingListId(),
        resolvedSession.getShoppingListNameSnapshot(),
        null);
  }

  public PurchaseView detail(Purchase purchase, List<PurchaseLine> lines) {
    ShoppingSession session = sessions.findById(purchase.getSourceSessionId()).orElseThrow();
    var checklistItems =
        checklist.findByShoppingSessionIdOrderByPositionIndexSnapshotAscIdAsc(session.getId());
    return view(
        purchase,
        lines,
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
      List<PurchaseLine> rawLines,
      List<PurchaseView.Line> detailLines,
      UUID shoppingListId,
      String shoppingListName,
      List<PurchaseView.ChecklistItem> checklist) {
    BigDecimal derivedTotal = PurchaseAnalytics.sumLineTotals(rawLines);
    BigDecimal budgetAmount = purchase.getBudgetAmount();
    return new PurchaseView(
        purchase.getId(),
        purchase.getSourceSessionId(),
        purchase.getCompletedAt(),
        purchase.getCurrency(),
        budgetAmount,
        derivedTotal,
        budgetAmount == null ? null : budgetAmount.subtract(derivedTotal),
        PurchaseAnalytics.budgetResult(budgetAmount, derivedTotal),
        rawLines.size(),
        PurchaseAnalytics.categoryComposition(rawLines, derivedTotal),
        detailLines,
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
