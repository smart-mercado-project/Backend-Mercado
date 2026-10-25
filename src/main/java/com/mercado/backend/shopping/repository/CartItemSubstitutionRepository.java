package com.mercado.backend.shopping.repository;

import com.mercado.backend.shopping.model.CartItemSubstitution;
import com.mercado.backend.shopping.model.SubstitutionStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CartItemSubstitutionRepository extends JpaRepository<CartItemSubstitution, UUID> {
  List<CartItemSubstitution> findByShoppingSessionIdAndStatusOrderByAppliedAtAsc(
      UUID shoppingSessionId, SubstitutionStatus status);

  Optional<CartItemSubstitution> findByIdAndShoppingSessionId(UUID id, UUID shoppingSessionId);
}
