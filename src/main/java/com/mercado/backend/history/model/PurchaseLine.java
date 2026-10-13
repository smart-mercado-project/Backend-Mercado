package com.mercado.backend.history.model;

import com.mercado.backend.shopping.model.CartItem;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "purchase_lines")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PurchaseLine {
  @Id private UUID id;

  @Column(name = "purchase_id", nullable = false)
  private UUID purchaseId;

  @Column(name = "source_cart_item_id")
  private UUID sourceCartItemId;

  @Column(name = "session_list_item_id")
  private UUID sessionListItemId;

  @Column(name = "sku_id")
  private UUID skuId;

  @Column(name = "name_snapshot", nullable = false, length = 200)
  private String nameSnapshot;

  @Column(name = "brand_snapshot", length = 120)
  private String brandSnapshot;

  @Column(name = "variant_snapshot", length = 160)
  private String variantSnapshot;

  @Column(name = "category_id_snapshot")
  private UUID categoryIdSnapshot;

  @Column(name = "category_name_snapshot", length = 120)
  private String categoryNameSnapshot;

  @Column(name = "category_path_snapshot", columnDefinition = "text")
  private String categoryPathSnapshot;

  @Column(name = "package_quantity_snapshot", precision = 18, scale = 6)
  private BigDecimal packageQuantitySnapshot;

  @Column(name = "package_unit_id_snapshot")
  private UUID packageUnitIdSnapshot;

  @Column(nullable = false, precision = 18, scale = 6)
  private BigDecimal quantity;

  @Column(name = "quantity_unit_id", nullable = false)
  private UUID quantityUnitId;

  @Column(name = "price_amount", nullable = false, precision = 14, scale = 2)
  private BigDecimal priceAmount;

  @Column(name = "price_basis_quantity", nullable = false, precision = 18, scale = 6)
  private BigDecimal priceBasisQuantity;

  @Column(name = "price_basis_unit_id", nullable = false)
  private UUID priceBasisUnitId;

  @Column(name = "line_total_amount", nullable = false, precision = 14, scale = 2)
  private BigDecimal lineTotalAmount;

  /** Snapshots one active cart line, with the category it had at completion. */
  public static PurchaseLine fromCartItem(
      UUID purchaseId,
      CartItem item,
      BigDecimal lineTotal,
      UUID categoryId,
      String categoryName,
      String categoryPath) {
    PurchaseLine line = new PurchaseLine();
    line.id = UUID.randomUUID();
    line.purchaseId = purchaseId;
    line.sourceCartItemId = item.getId();
    line.sessionListItemId = item.getSessionListItemId();
    line.skuId = item.getSkuId();
    line.nameSnapshot = item.getNameSnapshot();
    line.brandSnapshot = item.getBrandSnapshot();
    line.variantSnapshot = item.getVariantSnapshot();
    line.categoryIdSnapshot = categoryId;
    line.categoryNameSnapshot = categoryName;
    line.categoryPathSnapshot = categoryPath;
    line.packageQuantitySnapshot = item.getPackageQuantitySnapshot();
    line.packageUnitIdSnapshot = item.getPackageUnitIdSnapshot();
    line.quantity = item.getQuantity();
    line.quantityUnitId = item.getQuantityUnitId();
    line.priceAmount = item.getPriceAmount();
    line.priceBasisQuantity = item.getPriceBasisQuantity();
    line.priceBasisUnitId = item.getPriceBasisUnitId();
    line.lineTotalAmount = lineTotal;
    return line;
  }
}
