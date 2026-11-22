# Domain: purchase history

[Back to the database overview](../mercado-database.md)

This domain records the fact that a shopping session was completed and preserves the lines that
made up that purchase. A Purchase is not a payment, fiscal receipt, or live cart. PurchaseLine
describes what was recorded at completion, not the current state of the catalog.

## Domain map

| Table | Concept | Relationship |
| --- | --- | --- |
| purchases | Completed shopping record | Belongs to one user and originates from one shopping session |
| purchase_lines | Historical item lines | Belong to a purchase; the link to a catalog presentation (SKU) and source cart line are optional |

![Shopping session completion and purchase-line snapshots](../../diagrams/purchase-history.svg)

The diagram is the relation map; the runtime flow below shows how the service writes and reads
these records.

## Runtime flow

1. `POST /api/shopping-sessions/{sessionId}/complete` locks the session, checks ownership and
   state, and requires at least one active cart line. A completed session returns its existing
   purchase on retry.
2. In one transaction, the service calculates rounded line totals, writes `purchases` and
   snapshot `purchase_lines`, creates a private `price_observations` row for each SKU-linked line,
   and marks the session `COMPLETED`. Manual lines have no SKU and create no observation. Any
   failure rolls the transaction back. The first completion returns `201`; a retry returns the
   existing purchase with `200`.
3. `GET /api/purchases` returns paged digital receipt summaries (filtered optionally by preset
   `period` `7D`, `30D`, `3M`, `6M`, `1Y` or explicit `from`/`to` dates) with `totalAmount`
   derived from `purchase_lines`, `budgetResult` (`WITHIN_BUDGET` or `OVER_BUDGET` and the
   non-negative difference), and `categoryComposition` grouped by category snapshots (with lines
   lacking a category grouped under `Uncategorized`). `GET /api/purchases/{purchaseId}` adds the
   purchase-line snapshots and resolves their unit codes from reference data; it does not reload
   historical descriptions from the current catalog. Store data is not exposed on purchase
   responses.
4. `GET /api/purchases/summary` computes Smart History overview metrics on the fly using
   `BigDecimal` over the authenticated user's stored `purchases` and `purchase_lines` (defaulting
   to `30D`, aligned to the configured application time zone `America/Recife`): period
   `totalSpent`, change against the immediately preceding period of equal length,
   `averagePerPurchase`, `purchaseCount`, `totalItems`, a chronological 6-month spending series,
   and rule-based insights (`spendingChange`, `topCategories`, and `largestPriceIncrease` across
   purchases in the period). Empty periods return zeros rather than errors, and no derived summary
   totals are persisted.
5. `GET /api/purchases/spending-series` returns the adaptive spending-over-time series for the
   Smart History bar chart over `period` (`7D`, `30D`, `3M`, `6M`, `1Y`, defaulting to `30D`) or a
   custom `from`/`to` range (up to 60 buckets). The server selects the bucket granularity
   automatically (`DAY` up to 14 days, `WEEK` Monday–Sunday for 15–120 days, `MONTH` over 120 days)
   in the configured application time zone (`America/Recife` by default), zero-fills empty buckets,
   flags partial boundary weeks or months with `partial: true`, computes `averagePerBucket` across
   all buckets, sets `enoughData` (`true` when at least 2 purchases exist in the range), and
   guarantees that `totalSpent` equals both the sum of the buckets and `GET /api/purchases/summary`
   for the same range.

![Purchase completion and write flow](../../diagrams/purchase-completion-flow.svg)

![Purchase history read flow](../../diagrams/purchase-history-read-flow.svg)

The unique source-session rule allows zero or one Purchase per ShoppingSession. The schema permits
zero PurchaseLines structurally; the completion operation is responsible for requiring at least
one eligible line before creating a Purchase.

## purchases — completed purchase

A Purchase exists when a ShoppingSession is completed. It has no separate status: the purchase
record is the fact of completion. One source session must not produce duplicate purchases.

**One row represents:** one completed shopping record for one user and one source session. It
summarizes recorded outlay; it is not a payment transaction or fiscal receipt.

| Field | Stored form | Meaning |
| --- | --- | --- |
| id | UUID<br>required<br>PK | UUID identifying the purchase. |
| user_id | UUID<br>required<br>FK → users.id / delete RESTRICT; shopping_sessions.user_id / delete RESTRICT | User that owns the purchase history. |
| source_session_id | UUID<br>required<br>FK → shopping_sessions.id / delete RESTRICT | Completed shopping session; unique among purchases. |
| store_id | UUID<br>optional<br>FK → stores.id / delete RESTRICT | Optional store context. |
| completed_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the session was completed. |
| currency | VARCHAR(3)<br>required<br>default 'BRL' | Currency for monetary amounts, initially BRL. |
| budget_amount | NUMERIC(14, 2)<br>optional | Optional session budget copied as historical context. |
| total_amount | NUMERIC(14, 2)<br>required | Total recorded outlay for this purchase; cannot be negative. |
| created_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the historical record was created. |

### Relationships and rules

- Each purchase belongs to one user and one source session.
- A source session can produce at most one purchase.
- The user on the purchase must match the owner of its source session.
- A purchase may have an optional store; absent store information remains absent.
- total_amount, budget_amount, and completed_at are historical values, not references to mutable
  aggregates.
- Completing a session with an empty cart is not a valid purchase.
- Cancellation does not create a Purchase.

An active ShoppingSession is mutable; its completed Purchase is immutable. The purchase is the
business history of the completed trip, not a continuing view of a mutable cart. A separate
Purchase status is unnecessary because the record itself means completion.

## purchase_lines — historical lines

PurchaseLine is a snapshot of an item actually recorded in the completed purchase. Its values
must remain understandable when the catalog or a category changes later.

**One row represents:** one item line included in the recorded purchase. It usually comes from a
cart line, but both its source cart link and its catalog SKU are optional to preserve manual items.

| Field | Stored form | Meaning |
| --- | --- | --- |
| id | UUID<br>required<br>PK | UUID identifying the purchase line. |
| purchase_id | UUID<br>required<br>FK → purchases.id / delete RESTRICT | Purchase that contains the line. |
| source_cart_item_id | UUID<br>optional<br>FK → cart_items.id / delete RESTRICT | Optional cart line from which the history was copied. |
| session_list_item_id | UUID<br>optional<br>FK → session_list_items.id / delete RESTRICT | Optional planned checklist entry linked to the source cart line at completion. |
| sku_id | UUID<br>optional<br>FK → skus.id / delete RESTRICT | Optional recognized catalog presentation. |
| name_snapshot | VARCHAR(200)<br>required | Required name as recorded at purchase time. |
| brand_snapshot | VARCHAR(120)<br>optional | Optional brand as recorded at purchase time. |
| variant_snapshot | VARCHAR(160)<br>optional | Optional variant as recorded at purchase time. |
| category_id_snapshot | UUID<br>optional | Optional category identifier at purchase time. |
| category_name_snapshot | VARCHAR(120)<br>optional | Optional category name at purchase time. |
| category_path_snapshot | TEXT<br>optional | Optional full category path at purchase time. |
| package_quantity_snapshot | NUMERIC(18, 6)<br>optional | Optional package contents at purchase time. |
| package_unit_id_snapshot | UUID<br>optional<br>FK → measurement_units.id / delete RESTRICT | Unit for package contents; paired with the quantity. |
| quantity | NUMERIC(18, 6)<br>required | Positive quantity recorded for the line. |
| quantity_unit_id | UUID<br>required<br>FK → measurement_units.id / delete RESTRICT | Unit for quantity. |
| price_amount | NUMERIC(14, 2)<br>required | Nonnegative monetary value per stated price basis. |
| price_basis_quantity | NUMERIC(18, 6)<br>required | Positive quantity to which price_amount applies. |
| price_basis_unit_id | UUID<br>required<br>FK → measurement_units.id / delete RESTRICT | Unit for the price basis. |
| line_total_amount | NUMERIC(14, 2)<br>required | Nonnegative outlay attributed to the line. |

### Snapshot and history rules

- SKU is optional so an item entered manually can still appear in purchase history.
- Product names, brand, variant, package, category, and price are snapshots. Current catalog values
  do not rewrite the past.
- Category snapshots preserve the classification used for historical analysis when a hierarchy is
  reorganized. When present, `category_path_snapshot` records the displayed path at purchase time.
  A catalog line takes its product's category; a produce line (no SKU, linked to a produce item)
  takes the produce item's category, such as "Produce > Fruits".
- source_cart_item_id is optional because not every historical line must originate from a
  catalog-resolved cart row.
- A source cart line may appear at most once in a given purchase.
- The final checklist remains on the completed source session. The purchase detail joins its
  immutable checklist snapshot to purchase lines by `session_list_item_id`; the user's later
  edits or soft deletion of the reusable list do not change this purchase view.
- Quantity, price basis, and package content must obey their quantity/unit pairing and positivity
  rules.
- A historical correction must be explicit and auditable; do not silently edit a confirmed line.

Purchase and PurchaseLine represent immutable history. If a completed record needs correction,
record an explicit correction or audit event; do not silently edit the original purchase.

## Completion as a domain operation

Completion is one business event: validate that the session is active, validate a nonempty set of
eligible cart lines, calculate each line total with exact decimal arithmetic, round each line to two
currency decimal places using HALF_UP, sum those rounded line totals, create the purchase and its
line snapshots, and mark the session completed. These effects must succeed or fail together.

The operation is idempotent: retrying after a client timeout returns the purchase for that source
session instead of creating a duplicate. The unique session reference supplies this guarantee.
The purchase total equals the sum of its already-rounded line totals. Monetary calculations use
`BigDecimal`; binary floating-point values are not a source of truth.

## Analytics boundaries

- Purchase lines represent actual recorded outlay, not a comparison estimate.
- Summary totals, monthly spending series, receipt totals, budget results, category composition,
  and rule-based insights are derived at read time with `BigDecimal` from `purchase_lines` and
  `purchases`; no derived summary aggregate is persisted.
- Price observations and historical purchase-line prices are time-bound evidence. Any insight or
  comparison using historical prices preserves their observation timestamps and never presents them
  as guaranteed current prices.
- Manual items remain usable in history, category composition (`Uncategorized`), and rule-based
  price-increase insights even when no SKU exists.
- Category and SKU analysis is derived strictly from snapshots and references; catalog changes must
  not silently rewrite old purchases.
- Remaining under budget (`WITHIN_BUDGET`) must not be reported as substitution savings.
- A historical price observation is not proof of a current price.

## What the database guarantees

| Guarantee | Effect |
| --- | --- |
| One purchase per source session | A unique constraint prevents a source session from producing duplicate purchase rows. |
| Purchase ownership | The purchase user must match the owner of its source shopping session. |
| Nonnegative amounts | Purchase total, budget, line price, and line total cannot be negative; quantity and price basis must be positive. |
| Purchase-line reference | Each line points to an existing purchase. Optional SKU and cart references must point to existing rows. |
| Source line uniqueness | A non-null cart source line can appear at most once within one purchase. Manual lines with a null source are not collapsed by this unique rule. |

The schema does not require the source session to have status COMPLETED, require a nonempty set of
lines, prove each source cart line came from that purchase's source session, or reconcile
`total_amount` with the sum of line totals. The completion service must validate these conditions
and create the purchase, its lines, and the completed session together. The unique source-session
rule provides an important retry boundary, but the service still needs an idempotent response.

The schema stores immutable purchase snapshots and prevents deleting a user while purchase history
still references that user. The completion operation exposes no ordinary update path for a
completed Purchase or PurchaseLine. A correction is an explicit, auditable record and does not
rewrite the original snapshot.

## See also

- [Database overview](../mercado-database.md)
- [Planning and active shopping](planning-and-shopping.md)
- [Identity and access](identity-and-access.md)
- [Catalog and pricing](catalog-and-pricing.md)
- [Reference data and measurements](reference-data.md)
