package com.mercado.backend.planning.repository;

import com.mercado.backend.planning.model.ShoppingListItem;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ShoppingListItemRepository extends JpaRepository<ShoppingListItem, UUID> {
  List<ShoppingListItem> findByShoppingListIdOrderByPositionIndexAscIdAsc(UUID shoppingListId);

  Optional<ShoppingListItem> findByIdAndShoppingListId(UUID id, UUID shoppingListId);
}
