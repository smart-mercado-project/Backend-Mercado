# Domain: planning and active shopping

[Back to the database overview](../mercado-database.md)

This domain separates reusable intent from actions taken during a specific shopping trip. A list
can be changed for future use; a shopping session preserves its own checklist and cart. The cart
records selected items and prices, including manual items that have no catalog SKU.

## Domain map

| Table | Purpose | Main relationship |
| --- | --- | --- |
| shopping_lists | Reusable plan | Owned by a user |
| shopping_list_items | Planned intent | Belongs to a list; SKU is optional |
| shopping_sessions | Shopping trip in progress | Owned by a user; may start from a list and store |
| session_list_items | Checklist for one trip | Belongs to a session; may reference its source list item |
| cart_items | Items actually selected | Belongs to a session; SKU and checklist links are optional |
| cart_item_substitutions | Decision to replace one cart line with another | Connects two lines in the same session |

```mermaid
erDiagram
    USERS ||--o{ SHOPPING_LISTS : owns
    SHOPPING_LISTS ||--o{ SHOPPING_LIST_ITEMS : contains
    SKUS o|--o{ SHOPPING_LIST_ITEMS : optionally_selects
    USERS ||--o{ SHOPPING_SESSIONS : owns
    SHOPPING_LISTS o|--o{ SHOPPING_SESSIONS : may_start
    STORES o|--o{ SHOPPING_SESSIONS : context_for
    SHOPPING_SESSIONS ||--o{ SESSION_LIST_ITEMS : has_checklist
    SHOPPING_LIST_ITEMS o|--o{ SESSION_LIST_ITEMS : may_be_origin
    SHOPPING_SESSIONS ||--o{ CART_ITEMS : contains
    SESSION_LIST_ITEMS o|--o{ CART_ITEMS : may_be_fulfilled_by
    SKUS o|--o{ CART_ITEMS : identifies
    PRICE_OBSERVATIONS o|--o{ CART_ITEMS : may_support_price
    SHOPPING_SESSIONS ||--o{ CART_ITEM_SUBSTITUTIONS : records
    CART_ITEMS ||--o{ CART_ITEM_SUBSTITUTIONS : source_line
    CART_ITEMS ||--o{ CART_ITEM_SUBSTITUTIONS : replacement_line
```

The diagram separates the reusable list from the trip-specific checklist and cart. A list item,
SKU, store, checklist link, or price observation may be absent where shown. The database also
enforces that a session's list has the same user owner and that a cart line's checklist item
belongs to that same session; other workflow checks are listed below.

## shopping_lists — reusable list

A ShoppingList is a reusable plan. It has no budget of its own; the shopping session owns the
budget. A list can contain a generic item such as “tomatoes, 1 kg” or an item linked to a specific
SKU.

**One row represents:** one saved list owned by one user. Reusing it starts a new shopping
context; it is not itself a shopping trip.

| Field | Stored form | Meaning |
| --- | --- | --- |
| id | UUID<br>required<br>PK | UUID identifying the list. |
| user_id | UUID<br>required<br>FK → users.id / delete RESTRICT | User that owns the list. |
| name | VARCHAR(160)<br>required | User-facing list name. |
| created_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the list was created. |
| updated_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the list was last changed. |
| last_used_at | TIMESTAMP(6) WITH TIME ZONE<br>optional | Optional time the list last seeded a shopping session. |

The pair id/user_id is unique so a session can refer to a list only when the list belongs to
the same user.

## shopping_list_items — planned items

ShoppingListItem represents intent, not what was purchased.

**One row represents:** one planned line in one reusable list. It may identify a SKU or preserve a
generic name until the shopper chooses a presentation.

| Field | Stored form | Meaning |
| --- | --- | --- |
| id | UUID<br>required<br>PK | UUID identifying the planned item. |
| shopping_list_id | UUID<br>required<br>FK → shopping_lists.id / delete RESTRICT | List containing the item. |
| sku_id | UUID<br>optional<br>FK → skus.id / delete RESTRICT | Optional catalog presentation selected during planning. |
| name_snapshot | VARCHAR(200)<br>required | Required name retained even when an SKU is linked. |
| brand_snapshot | VARCHAR(120)<br>optional | Optional brand as understood when planned. |
| variant_snapshot | VARCHAR(160)<br>optional | Optional variant as understood when planned. |
| planned_quantity | NUMERIC(18, 6)<br>optional | Optional desired quantity. |
| planned_unit_id | UUID<br>optional<br>FK → measurement_units.id / delete RESTRICT | Unit for planned_quantity; both are present or both absent. |
| position_index | INTEGER<br>required<br>default 0 | User-visible order within the list. |
| created_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the item was added. |
| updated_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the item was last changed. |

A generic item can be resolved to an SKU later without changing the meaning of the reusable list.
Planned quantity is not actual purchased quantity. A positive planned quantity requires a unit and
cannot be zero or negative.

ShoppingList and ShoppingListItem are reusable planning records. The budget belongs to the
shopping session, not to the reusable list.

## shopping_sessions — active shopping trip

A ShoppingSession exists when the shopping trip has actually started, not while an unconfirmed
preparation form is open. REVIEW is a user-interface step, not a persisted session status.

**One row represents:** one trip in progress or one trip that ended as completed or cancelled. Its
budget, optional list, and optional store describe this trip, not a recurring preference.

| Field | Stored form | Meaning |
| --- | --- | --- |
| id | UUID<br>required<br>PK | UUID identifying the shopping trip. |
| user_id | UUID<br>required<br>FK → users.id / delete RESTRICT; shopping_lists.user_id / delete RESTRICT | User that owns the trip. |
| status | VARCHAR(16)<br>required | ACTIVE, COMPLETED, or CANCELLED. |
| budget_amount | NUMERIC(14, 2)<br>optional | Optional ceiling for this trip; it may be exceeded. |
| currency | VARCHAR(3)<br>required<br>default 'BRL' | Currency for the budget, initially BRL. |
| shopping_list_id | UUID<br>optional<br>FK → shopping_lists.id / delete RESTRICT | Optional source list; it must belong to the same user. |
| store_id | UUID<br>optional<br>FK → stores.id / delete RESTRICT | Optional store context. |
| started_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the trip began. |
| completed_at | TIMESTAMP(6) WITH TIME ZONE<br>optional | Time of completion when status is COMPLETED. |
| created_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the session record was created. |
| version | BIGINT<br>required<br>default 0 | Concurrency marker used to detect conflicting updates. |

### Relationships and rules

- A session belongs to one user and may refer to one of that user's lists.
- A session may start without a list, budget, or known store.
- ACTIVE, COMPLETED, and CANCELLED are domain states. REVIEW is not a fourth state.
- The budget is informational. It may be exceeded; remaining budget may be negative.
- Cart total, remaining budget, and budget-used percentage are derived from active cart lines.
- A completed or cancelled session should no longer accept ordinary cart edits.

Each user may have at most one ACTIVE shopping session. Completing or cancelling that session
allows the user to start another trip. A partial unique index enforces this rule even when two
requests attempt to start a session concurrently.

## session_list_items — checklist for one trip

When a session starts from a list, the backend copies each planned item into a SessionListItem.
That row freezes the item name and optional planned quantity and unit for this trip. Editing the
reusable list later affects future sessions only.

**One row represents:** one checklist entry for one shopping session. The session snapshot is the
source used to display the plan; the optional source-list reference exists only for traceability.

| Field | Stored form | Meaning |
| --- | --- | --- |
| id | UUID<br>required<br>PK | UUID identifying the checklist item. |
| shopping_session_id | UUID<br>required<br>FK → shopping_sessions.id / delete RESTRICT | Session to which the checklist item belongs. |
| shopping_list_item_id | UUID<br>optional<br>FK → shopping_list_items.id / delete SET NULL | Optional source item from the reusable list. |
| name_snapshot | VARCHAR(200)<br>required | Name as it appeared when the session was created. |
| planned_quantity_snapshot | NUMERIC(18, 6)<br>optional | Optional planned quantity copied into the session. |
| planned_unit_id_snapshot | UUID<br>optional<br>FK → measurement_units.id / delete RESTRICT | Unit for the copied quantity; paired with it. |
| checklist_status | VARCHAR(16)<br>required<br>default 'PENDING' | PENDING, CHECKED, or SKIPPED. |
| created_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the checklist entry was created. |

### Checklist status is not fulfillment

`checklist_status` records the user's manual action (`PENDING`, `CHECKED`, or `SKIPPED`). It does
not record fulfillment and changing it never adds a CartItem. Fulfillment (`PENDING`, `PARTIAL`, or
`FULFILLED`) is derived by comparing the planned quantity with linked ACTIVE cart quantities after
converting them to compatible units. For example, two 1 kg cart lines can fulfill a 2 kg plan. If
the units cannot be converted reliably, the system cannot claim full fulfillment.

Setting an item to SKIPPED is blocked while it has any linked ACTIVE CartItem. An ACTIVE CartItem
also cannot be added or linked to a checklist item already marked SKIPPED. The database serializes
these checks against the checklist row so concurrent writes cannot violate the rule. The shopper
must first remove or replace the active cart line before skipping that checklist item.

## cart_items — selected cart lines

CartItem records an item chosen during the trip. An SKU is optional so manual entry remains
possible even when catalog search or barcode lookup fails.

**One row represents:** one selected cart line in one shopping session. It stores the chosen
quantity and price basis along with display snapshots, whether the line has a catalog SKU or not.

| Field | Stored form | Meaning |
| --- | --- | --- |
| id | UUID<br>required<br>PK | UUID identifying the cart line. |
| shopping_session_id | UUID<br>required<br>FK → shopping_sessions.id / delete RESTRICT; session_list_items.shopping_session_id / delete RESTRICT | Session containing the line. |
| sku_id | UUID<br>optional<br>FK → skus.id / delete RESTRICT; price_observations.sku_id / delete RESTRICT | Optional catalog presentation. |
| session_list_item_id | UUID<br>optional<br>FK → session_list_items.id / delete RESTRICT | Optional checklist item the line fulfills; if present, it belongs to the same session. |
| price_observation_id | UUID<br>optional<br>FK → price_observations.id / delete RESTRICT | Optional observation supporting the selected price. |
| name_snapshot | VARCHAR(200)<br>required | Required name used in this session. |
| brand_snapshot | VARCHAR(120)<br>optional | Optional brand used in this session. |
| variant_snapshot | VARCHAR(160)<br>optional | Optional variant used in this session. |
| package_quantity_snapshot | NUMERIC(18, 6)<br>optional | Optional package contents retained for this line. |
| package_unit_id_snapshot | UUID<br>optional<br>FK → measurement_units.id / delete RESTRICT | Unit for package contents; paired with the quantity. |
| quantity | NUMERIC(18, 6)<br>required | Positive quantity selected for the line. |
| quantity_unit_id | UUID<br>required<br>FK → measurement_units.id / delete RESTRICT | Unit in which the line quantity is expressed. |
| price_amount | NUMERIC(14, 2)<br>required | Nonnegative monetary value used in this session. |
| price_basis_quantity | NUMERIC(18, 6)<br>required | Positive quantity to which price_amount applies. |
| price_basis_unit_id | UUID<br>required<br>FK → measurement_units.id / delete RESTRICT | Unit for the price basis. |
| status | VARCHAR(16)<br>required<br>default 'ACTIVE' | ACTIVE, REPLACED, or REMOVED. Only ACTIVE contributes to the current cart total. |
| added_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the line was added. |
| updated_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the line was last changed. |
| version | BIGINT<br>required<br>default 0 | Concurrency marker used to detect conflicting updates. |

### Snapshot and calculation rules

- Name, brand, variant, package, and price details preserve what the shopper saw and selected.
- The snapshot remains meaningful if the catalog changes after the session.
- A line may represent package count, measured mass/volume, or unit count according to selling
  mode.
- A quantity and its unit must be compatible with the selling mode and price basis.
- A referenced PriceObservation explains where a value came from; the CartItem snapshot remains
  the value used for this trip.
- Calculate a line's outlay as `price_amount × converted quantity ÷ price_basis_quantity`. Round
  each line to two currency decimals using `HALF_UP`, then sum those rounded line totals. Use
  `BigDecimal` for the calculation.
- Only ACTIVE lines contribute to the current subtotal and are copied into PurchaseLine records.
- A session-list reference and any price/SKU reference must remain consistent with the same
  shopping context.

ShoppingListItem is the reusable plan; CartItem is a selected item in one active trip. A CartItem
may link to a SessionListItem when it fulfills that trip's checklist, but it is never a replacement
for the reusable ShoppingListItem.

## cart_item_substitutions — substitution history

CartItemSubstitution records an accepted replacement between two lines in the same shopping
session. A comparison result by itself is calculated data and need not become a permanent row.

**One row represents:** one recorded replacement decision with a source line, a replacement
line, the amounts used for the estimate, and the decision's current recorded status.

| Field | Stored form | Meaning |
| --- | --- | --- |
| id | UUID<br>required<br>PK | UUID identifying the substitution event. |
| shopping_session_id | UUID<br>required<br>FK → shopping_sessions.id / delete RESTRICT; cart_items.shopping_session_id / delete RESTRICT; cart_items.shopping_session_id / delete RESTRICT | Session containing both lines. |
| source_cart_item_id | UUID<br>required<br>FK → cart_items.id / delete RESTRICT | Cart line being replaced. |
| replacement_cart_item_id | UUID<br>required<br>FK → cart_items.id / delete RESTRICT | Cart line replacing the source. |
| original_total_amount | NUMERIC(14, 2)<br>required | Outlay represented by the source at decision time. |
| replacement_total_amount | NUMERIC(14, 2)<br>required | Outlay represented by the replacement at decision time. |
| estimated_savings_amount | NUMERIC(14, 2)<br>required | Estimated difference recorded at decision time. |
| status | VARCHAR(16)<br>required | APPLIED or REVERTED. |
| applied_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the replacement was accepted. |
| reverted_at | TIMESTAMP(6) WITH TIME ZONE<br>optional | Optional time the substitution was reversed. |

The source and replacement must be distinct and belong to the same session. Applying a replacement
validates that the source is ACTIVE, creates the replacement as ACTIVE, changes the source to
REPLACED, and records the action in one transaction. The active replacement alone contributes to
the cart total. Reversing the latest independent action marks it REVERTED, restores the source to
ACTIVE, and marks the replacement REMOVED in one transaction. A reversal cannot leave a later
dependent substitution partially active.

### Estimated savings are not realized savings

estimated_savings_amount captures a decision-time estimate. It is not automatically the savings
realized in the completed purchase. Later quantity or price changes, removals, or reversals may
invalidate the estimate. Remaining under budget is not savings attributable to a substitution.
The system records each decision-time estimate but does not report an aggregate realized saving
unless a reconciliation calculation can account for the final purchased lines, quantity changes,
later substitutions, removals, and reversals. Remaining under budget is never substitution savings.

### Example: one reusable plan, one trip, and two cart choices

Ana's reusable list contains “tomatoes”, quantity 2 KG, with no SKU. When she starts a trip from
that list, `shopping_sessions` records the user, optional source list, budget, and status. The
session receives a checklist row with the name and quantity snapshot. The original list can then
be edited for next week without changing this trip's snapshot.

In the market, Ana chooses loose tomatoes and adds 1.2 KG at BRL 7.50 per KG. The cart line may
link to the checklist row, but it does not need a SKU. If Ana later adds another 0.8 KG line, the
two lines together represent the planned 2 KG when the units are compatible. Marking the checklist
CHECKED remains a separate action from quantitative fulfillment. If Ana later skips this checklist
item, she must first remove or replace its linked ACTIVE lines; skipping does not silently delete
or detach cart data.

If Ana replaces one line with a catalog alternative, the substitution event links the source and
replacement cart lines in the same session and stores its decision-time estimate. It does not by
itself prove realized savings in the final purchase. Only the latest independent substitution
can be reversed without first resolving any later action that depends on it.

## What the database guarantees

| Guarantee | Effect |
| --- | --- |
| List and session ownership | A list belongs to one user. A session that references a list must use the same user owner. |
| One ACTIVE session per user | A partial unique index rejects a second ACTIVE session for the same user. |
| Session status shape | The stored status must be ACTIVE, COMPLETED, or CANCELLED; a COMPLETED row requires `completed_at`. The database does not enforce legal state transitions. |
| Session checklist and cart ownership | A checklist entry belongs to a session; a cart line's checklist reference, when present, must belong to the same session. |
| Cart price source | A cart line that cites a price observation must also use that observation's SKU. A manual cart line cannot cite a canonical SKU price observation. |
| Quantity and amount shape | Planned quantities, selected quantities, package contents, and price bases obey paired-unit and positivity checks where defined; prices and substitution amounts cannot be negative. |
| Checklist and cart state values | Stored checklist, cart, and substitution statuses must come from their schema-defined sets. |
| Substitution references and active uniqueness | Source and replacement are distinct cart rows in the declared session. Partial unique indexes allow at most one APPLIED substitution per source line and per replacement line. |
| SKIPPED checklist guard | Database triggers reject SKIPPED when a linked CartItem is ACTIVE and reject ACTIVE cart lines linked to a SKIPPED item. |

The source list-item reference on a checklist entry is optional and points to an existing list
item, but the foreign key does not prove that it came from the exact list selected by the session
or that both records belong to the same user. The application must validate that provenance.
The database also does not validate unit dimension or selling-mode compatibility, calculate
quantitative checklist fulfillment, or run the complete substitution use case. Those operations
must use the domain rules above; applying or reversing a substitution must update both cart lines
and its audit row atomically.

## See also

- [Database overview](../mercado-database.md)
- [Identity and access](identity-and-access.md)
- [Reference data and measurements](reference-data.md)
- [Catalog and pricing](catalog-and-pricing.md)
- [Purchase history](purchase-history.md)
