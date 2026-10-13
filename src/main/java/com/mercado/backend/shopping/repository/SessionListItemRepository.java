package com.mercado.backend.shopping.repository;

import com.mercado.backend.shopping.model.SessionListItem;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SessionListItemRepository extends JpaRepository<SessionListItem, UUID> {
  List<SessionListItem> findByShoppingSessionIdOrderByPositionIndexSnapshotAscIdAsc(UUID sessionId);

  Optional<SessionListItem> findByIdAndShoppingSessionId(UUID id, UUID sessionId);
}
