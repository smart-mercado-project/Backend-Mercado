package com.mercado.backend.shopping.repository;

import com.mercado.backend.shopping.model.CartItem;
import com.mercado.backend.shopping.model.CartItemStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CartItemRepository extends JpaRepository<CartItem, UUID> {
  List<CartItem> findByShoppingSessionIdAndStatusOrderByAddedAtAscIdAsc(
      UUID shoppingSessionId, CartItemStatus status);

  Optional<CartItem> findByIdAndShoppingSessionId(UUID id, UUID shoppingSessionId);

  boolean existsBySessionListItemIdAndStatus(UUID sessionListItemId, CartItemStatus status);
}
