package com.mercado.backend.history.repository;

import com.mercado.backend.history.model.PurchaseLine;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface PurchaseLineRepository extends JpaRepository<PurchaseLine, UUID> {
  List<PurchaseLine> findByPurchaseIdOrderByNameSnapshotAscIdAsc(UUID purchaseId);

  List<PurchaseLine> findByPurchaseIdInOrderByNameSnapshotAscIdAsc(Collection<UUID> purchaseIds);

  @Query(
      "select l.purchaseId as purchaseId, count(l) as lineCount from PurchaseLine l"
          + " where l.purchaseId in :purchaseIds group by l.purchaseId")
  List<LineCount> countByPurchaseIds(Collection<UUID> purchaseIds);

  interface LineCount {
    UUID getPurchaseId();

    long getLineCount();
  }
}
