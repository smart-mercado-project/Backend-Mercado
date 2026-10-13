package com.mercado.backend.history.application;

import com.mercado.backend.history.model.Purchase;
import com.mercado.backend.history.repository.PurchaseLineRepository;
import com.mercado.backend.history.repository.PurchaseRepository;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
  private final PurchaseViews views;

  public PurchasePage list(UUID userId, int page, int size) {
    Page<Purchase> found =
        purchases.findByUserIdOrderByCompletedAtDescIdDesc(
            userId, PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, MAX_PAGE_SIZE)));
    Map<UUID, Long> counts =
        found.isEmpty()
            ? Map.of()
            : lines.countByPurchaseIds(found.map(Purchase::getId).toList()).stream()
                .collect(
                    Collectors.toMap(
                        PurchaseLineRepository.LineCount::getPurchaseId,
                        PurchaseLineRepository.LineCount::getLineCount));
    return new PurchasePage(
        found
            .map(
                purchase ->
                    views.summary(purchase, counts.getOrDefault(purchase.getId(), 0L).intValue()))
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
