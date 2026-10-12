package com.mercado.backend.planning.repository;

import com.mercado.backend.planning.model.ShoppingList;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface ShoppingListRepository extends JpaRepository<ShoppingList, UUID> {
  List<ShoppingList> findByUserIdAndDeletedAtIsNullOrderByUpdatedAtDescIdDesc(UUID userId);

  Optional<ShoppingList> findByIdAndUserIdAndDeletedAtIsNull(UUID id, UUID userId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query(
      "select l from ShoppingList l where l.id = :id and l.userId = :userId and l.deletedAt is null")
  Optional<ShoppingList> lockVisible(UUID id, UUID userId);
}
