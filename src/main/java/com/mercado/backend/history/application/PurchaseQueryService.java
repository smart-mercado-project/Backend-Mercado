package com.mercado.backend.history.application;

import com.mercado.backend.history.model.Purchase;
import com.mercado.backend.history.model.PurchaseLine;
import com.mercado.backend.history.repository.PurchaseLineRepository;
import com.mercado.backend.history.repository.PurchaseRepository;
import com.mercado.backend.shopping.model.ShoppingSession;
import com.mercado.backend.shopping.repository.ShoppingSessionRepository;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PurchaseQueryService {
  public static final int MAX_PAGE_SIZE = 100;

  private final PurchaseRepository purchases;
  private final PurchaseLineRepository lines;
  private final ShoppingSessionRepository sessions;
  private final PurchaseViews views;
  private final Clock clock;

  public PurchasePage list(UUID userId, int page, int size) {
    return list(userId, null, null, null, page, size);
  }

  public PurchasePage list(UUID userId, String period, String from, String to, int page, int size) {
    Optional<HistoryPeriod> resolvedPeriod = HistoryPeriod.resolveOptional(period, from, to, clock);
    PageRequest pageable = PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, MAX_PAGE_SIZE));
    Page<Purchase> found =
        resolvedPeriod
            .map(
                window ->
                    purchases.findByUserIdAndCompletedAtRange(
                        userId, window.startInclusive(), window.endExclusive(), pageable))
            .orElseGet(() -> purchases.findByUserIdOrderByCompletedAtDescIdDesc(userId, pageable));
    if (found.isEmpty()) {
      return new PurchasePage(List.of(), found.getNumber(), found.getSize(), 0);
    }

    List<UUID> purchaseIds = found.map(Purchase::getId).toList();
    Map<UUID, List<PurchaseLine>> linesByPurchase = new LinkedHashMap<>();
    for (PurchaseLine line : lines.findByPurchaseIdInOrderByNameSnapshotAscIdAsc(purchaseIds)) {
      linesByPurchase.computeIfAbsent(line.getPurchaseId(), ignored -> new ArrayList<>()).add(line);
    }
    List<UUID> sessionIds = found.map(Purchase::getSourceSessionId).toList();
    Map<UUID, ShoppingSession> sessionsById =
        sessions.findAllById(sessionIds).stream()
            .collect(Collectors.toMap(ShoppingSession::getId, Function.identity()));

    return new PurchasePage(
        found
            .map(
                purchase ->
                    views.summary(
                        purchase,
                        linesByPurchase.getOrDefault(purchase.getId(), List.of()),
                        sessionsById.get(purchase.getSourceSessionId())))
            .toList(),
        found.getNumber(),
        found.getSize(),
        found.getTotalElements());
  }

  public PurchaseView get(UUID userId, UUID purchaseId) {
    Purchase purchase =
        purchases.findByIdAndUserId(purchaseId, userId).orElseThrow(PurchaseNotFoundException::new);
    return views.detail(
        purchase, lines.findByPurchaseIdOrderByNameSnapshotAscIdAsc(purchase.getId()));
  }

  public record PurchasePage(List<PurchaseView> items, int page, int size, long total) {}
}
