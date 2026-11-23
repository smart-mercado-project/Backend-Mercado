# Domain: planning and active shopping

[Back to the database overview](../mercado-database.md)

This domain traces reusable shopping intent into a trip-specific checklist and then into the cart
lines selected during a shopping trip. A cart line may be manual and unlinked to a catalog SKU (one
specific, selectable product presentation).

## Domain map

| Table | Purpose | Main relationship |
| --- | --- | --- |
| shopping_lists | Reusable plan | Owned by a user |
| shopping_list_items | Planned intent | Belongs to a list; SKU is optional |
| shopping_sessions | Shopping trip in progress | Owned by a user; may reference a source list and store |
| session_list_items | Checklist for one trip | Belongs to a session; may reference its source list item |
| cart_items | Items actually selected | Belongs to a session; SKU and checklist links are optional |
| cart_item_substitutions | Decision to replace one cart line with another | Connects two lines in the same session |

### Reusable plan and trip checklist

![Reusable shopping lists and trip-specific checklist snapshots](../../diagrams/planning-model.svg)

### Active session and cart

![Shopping session, cart lines, and substitution records](../../diagrams/active-shopping.svg)

The list is reusable intent; creating a trip from it snapshots planned entries into a checklist.
Cart lines represent choices made during that trip and may link back to the checklist entries they
address. A session may have no budget or known store; a cart line may be manual and have no SKU.

## Runtime flow

1. `POST /api/shopping-sessions` creates the authenticated user's active session.
2. Cart-item requests write the selected line and its descriptive, quantity, and price snapshots.
   On a successful write, the response contains the reassembled session.
3. Session reads load `ACTIVE` cart items, enrich SKU attribution from the catalog, and calculate
   line totals, per-line `comparablePrice`, and session summary fields. The comparable price
   expresses unit price; summary fields aggregate the active cart.
4. A substitution writes the replacement line, marks the original `REPLACED`, and records both
   line totals in `cart_item_substitutions`. Its estimate is `max(originalTotal - replacementTotal,
   0)`; reversal is allowed only while the event is `APPLIED` and the replacement is `ACTIVE`.
5. A scheduled job reminds the owner of an `ACTIVE` session left untouched for the configured
   number of hours, once per session, with a push notification that opens the cart.

![Shopping session read flow](../../diagrams/session-read-flow.svg)

![Cart substitution and reversal flow](../../diagrams/substitution-flow.svg)

## shopping_lists — reusable list

A ShoppingList is a reusable plan. It has no budget of its own; the shopping session owns the
budget. An item can remain generic or link to a specific SKU.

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
| deleted_at | TIMESTAMP(6) WITH TIME ZONE<br>optional | Soft deletion marker; deleted lists are hidden and cannot seed new sessions. |

The pair id/user_id is unique so a session can reference only a list owned by the same user.
`last_used_at` records the most recent time the list seeded a shopping session.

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
| package_quantity_snapshot / package_unit_id_snapshot | NUMERIC(18, 6) / UUID<br>optional pair | Package presentation copied from an associated SKU. |
| planned_quantity | NUMERIC(18, 6)<br>optional | Optional desired quantity. |
| planned_unit_id | UUID<br>optional<br>FK → measurement_units.id / delete RESTRICT | Unit for planned_quantity; both are present or both absent. |
| position_index | INTEGER<br>required<br>default 0 | User-visible order within the list. |
| created_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the item was added. |
| updated_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the item was last changed. |

A generic item can be represented separately from an SKU in this model. Planned quantity is not
actual purchased quantity. A positive planned quantity requires a unit and cannot be zero or
negative. Editing planned intent does not rewrite snapshots already created for a trip.

ShoppingList and ShoppingListItem are reusable planning records. The budget belongs to the
shopping session, not to the reusable list.

## shopping_sessions — active shopping trip

A ShoppingSession represents a trip that has started, not an unconfirmed preparation form. REVIEW
is a user-interface step, not a persisted session status.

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
| shopping_list_name_snapshot | VARCHAR(160)<br>optional | Source list name when the trip began; unaffected by later renames. |
| store_id | UUID<br>optional<br>FK → stores.id / delete RESTRICT | Optional store context. |
| started_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the trip began. |
| completed_at | TIMESTAMP(6) WITH TIME ZONE<br>optional | Time of completion when status is COMPLETED. |
| created_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the session record was created. |
| version | BIGINT<br>required<br>default 0 | Concurrency marker used to detect conflicting updates. |
| last_activity_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the trip was started or last changed (cart lines, checklist, substitutions, budget, cancellation). Reading the session does not change it. |
| idle_reminder_sent_at | TIMESTAMP(6) WITH TIME ZONE<br>optional | Time the idle-trip reminder was reserved for this session; empty until then. A session is reminded at most once. |

### Relationships and rules

- A session may refer to one of the user's lists and an optional store.
- The session budget is its own trip value; it may be initialized from the user's default-budget preference or
  supplied for this trip.
- ACTIVE, COMPLETED, and CANCELLED are domain states. REVIEW is not a fourth state.
- The budget is informational. It may be exceeded; remaining budget may be negative.
- Cart total, remaining budget, and budget-used percentage are derived from active cart lines.
- A completed or cancelled session should no longer accept ordinary cart edits.
- An `ACTIVE` session whose `last_activity_at` is older than the configured idle time and whose
  `idle_reminder_sent_at` is empty is due for one push reminder once its owner has a device (see
  [Notifications](notifications.md)). Completed and cancelled sessions are never reminded. The
  partial index `idx_shopping_sessions_idle` serves this lookup.

Each user may have at most one ACTIVE shopping session. Completing or cancelling that session
allows the user to start another trip. A partial unique index enforces this rule even when two
requests attempt to start a session concurrently.

### Client-generated IDs

The app's offline queue may send a request again after losing its response, so session start and
cart line creation accept an optional `id` chosen by the client. No column is added: the client ID
becomes the row's primary key.

- **Session start.** If the user already has a session with that ID, the API returns it with 200,
  whatever its status, before checking for another ACTIVE session. A retried start therefore never
  fails with `ACTIVE_SHOPPING_SESSION_EXISTS` because of its own first attempt. An ID that
  identifies another user's session returns 409 `CLIENT_ID_CONFLICT`. Starts of one user are
  serialized by locking the user's row, so two concurrent retries create one session and copy the
  checklist once.
- **Cart line.** The API locks the session first and then looks the ID up. The same ID in the same
  session returns the session with 200 and changes nothing, even after the trip was completed or
  cancelled. The first write wins: a different payload in the retry is ignored, and no catalog
  check, checklist check, or capture event runs again. An ID used by a line of any other session,
  of this user or another, returns 409 `CLIENT_ID_CONFLICT` without revealing that line.
- A refused request creates nothing. A line refused with `CHECKLIST_ITEM_SKIPPED` can be sent again
  with the same ID and without `sessionListItemId`.
- Without an ID, the server generates one and every request creates a new row, as before. An
  empty string counts as an absent ID (the JSON reader turns it into null), so it is not
  idempotent; a value that is not a UUID returns 400 `MALFORMED_REQUEST`.
- IDs share one namespace across users, so clients send random UUIDs (version 4). Any version is
  accepted; a predictable value such as the nil UUID can only be used once.

Substitutions, completion, and lists do not take client IDs; completion is already idempotent.

## session_list_items — checklist for one trip

SessionListItem is a per-trip copy of a planned item, with a frozen name and optional planned
quantity/unit. It preserves what the shopper intended at the start of the trip even if the reusable
list changes later.

**One row represents:** one checklist entry for one shopping session. The session snapshot is the
source used to display the plan; the optional source-list reference exists only for traceability.

| Field | Stored form | Meaning |
| --- | --- | --- |
| id | UUID<br>required<br>PK | UUID identifying the checklist item. |
| shopping_session_id | UUID<br>required<br>FK → shopping_sessions.id / delete RESTRICT | Session to which the checklist item belongs. |
| shopping_list_item_id | UUID<br>optional<br>FK → shopping_list_items.id / delete SET NULL | Optional source item from the reusable list. |
| name_snapshot | VARCHAR(200)<br>required | Name as it appeared when the session was created. |
| sku_id_snapshot / brand_snapshot / variant_snapshot | UUID / VARCHAR(120) / VARCHAR(160)<br>optional | Catalog and descriptive identity copied at trip start. |
| package_quantity_snapshot / package_unit_id_snapshot | NUMERIC(18, 6) / UUID<br>optional pair | Package presentation copied at trip start. |
| position_index_snapshot | INTEGER<br>required | Display order at trip start. |
| planned_quantity_snapshot | NUMERIC(18, 6)<br>optional | Optional planned quantity copied into the session. |
| planned_unit_id_snapshot | UUID<br>optional<br>FK → measurement_units.id / delete RESTRICT | Unit for the copied quantity; paired with it. |
| checklist_status | VARCHAR(16)<br>required<br>default 'PENDING' | PENDING, CHECKED, or SKIPPED. |
| created_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the checklist entry was created. |

### Checklist status is not fulfillment

`checklist_status` records a user's manual action (`PENDING`, `CHECKED`, or `SKIPPED`); it is
distinct from quantitative fulfillment. The API exposes linked active cart lines separately;
quantitative fulfillment is a comparison concern and is not stored as checklist state.

Database triggers reject SKIPPED while an item has a linked ACTIVE CartItem and reject an ACTIVE
cart line linked to a SKIPPED item. These stored-state guards keep checklist and cart state
consistent.

## cart_items — selected cart lines

CartItem records an item chosen during the trip. An SKU is optional so manual entry remains
possible even when catalog search or barcode lookup fails.

For a catalog-linked line, the server copies name, brand, variant, and package contents from the
resolved SKU; the shopper can change quantity and price, but not those identity snapshots. A manual
line keeps shopper-entered descriptions and has no shared catalog identifier. Completing a line
linked to an unavailable SKU requires replacing that line first.

**One row represents:** one selected cart line in one shopping session. It stores the chosen
quantity and price basis along with display snapshots, whether the line has a catalog SKU or not.

| Field | Stored form | Meaning |
| --- | --- | --- |
| id | UUID<br>required<br>PK | UUID identifying the cart line. |
| shopping_session_id | UUID<br>required<br>FK → shopping_sessions.id / delete RESTRICT; session_list_items.shopping_session_id / delete RESTRICT | Session containing the line. |
| sku_id | UUID<br>optional<br>FK → skus.id / delete RESTRICT; price_observations.sku_id / delete RESTRICT | Optional catalog presentation. |
| session_list_item_id | UUID<br>optional<br>FK → session_list_items.id / delete RESTRICT | Optional checklist entry this cart line addresses; it must belong to the same session. |
| price_observation_id | UUID<br>optional<br>FK → price_observations.id / delete RESTRICT | Optional observation that provides context for the line's price; its SKU must match the cart line. Completion can create a separate dated observation. |
| produce_item_id | UUID<br>optional<br>FK → produce_items.id / delete RESTRICT<br>CHECK | Produce item a line without a SKU names, such as "Tomate italiano"; never set together with sku_id. |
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
| entry_method | VARCHAR(16)<br>required<br>default 'MANUAL'<br>CHECK | How the line's identity was filled in: MANUAL, BARCODE, CATALOG_SEARCH, HISTORY, SHELF_LABEL, PRODUCE_SIGN, PRODUCE_LIST, or PRODUCE_CAMERA. Set when the line is added and never changed. |
| price_source | VARCHAR(16)<br>required<br>default 'MANUAL'<br>CHECK | How the price was filled in: MANUAL, SHELF_LABEL, or PRODUCE_SIGN. |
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
- `entry_method` and `price_source` are reported by the client, which alone knows how a field was
  filled in; they feed product metrics and never affect totals or access. Lines added before they
  existed are MANUAL. The defaults stay in the schema so that an older application version can
  still insert lines; the application always writes both.
- Changing `price_amount` without a new `price_source` makes the line MANUAL (the shopper corrected
  the read price); sending the same price keeps the source. A replacement line carries its own
  values, and the replaced line keeps its own.

ShoppingListItem is the reusable plan; CartItem is a selected item in one active trip. A CartItem
may link to a SessionListItem when it fulfills that trip's checklist, but it is never a replacement
for the reusable ShoppingListItem.

## produce_items — produce reference list

ProduceItem names a loose fruit or vegetable so a manual cart line gets a real name and category
without becoming a catalog SKU. A species row has `slug = species`; its varieties share the species
("banana", "banana-prata", "banana-nanica"). The list is seeded by migration and read by the app
through `GET /api/capture/produce`; produce signs are matched against names and synonyms.

**One row represents:** one species or variety of produce.

| Field | Stored form | Meaning |
| --- | --- | --- |
| id | UUID<br>required<br>PK | UUID identifying the item. |
| slug | VARCHAR(60)<br>required<br>unique, CHECK | Stable key sent by clients as `produceSlug`. |
| name | VARCHAR(120)<br>required | Display name used as the cart line name. |
| species | VARCHAR(60)<br>required<br>CHECK | Species shared by its varieties; the label recognition models use. |
| category_id | UUID<br>required<br>FK → categories.id / delete RESTRICT | Produce category copied into purchase history. |
| default_unit_id | UUID<br>required<br>FK → measurement_units.id / delete RESTRICT | Unit the item is usually sold by (KG or UNIT); used when a sign prints no unit. |
| aliases | TEXT[]<br>required<br>default '{}' | Regional synonyms, lowercase and accent-free (macaxeira, aipim). |
| sort_order | INTEGER<br>required | Display order: a species before its varieties. |
| active | BOOLEAN<br>required | Inactive items are not listed and cannot name new lines. |

- A line names either a SKU or a produce item (`ck_cart_items_sku_or_produce`).
- Completion copies the produce item's category into the purchase line snapshot.

## capture_events — produce model answers

CaptureEvent records what the on-device produce model suggested for a photo and the produce item the
shopper confirmed, to measure the model in real use (how often its top answer is accepted). The app
sends it as `captureFeedback` with a cart line whose `entryMethod` is `PRODUCE_CAMERA`; it is
written in the same transaction as the line, or the replacement line of a substitution.

**One row represents:** one cart line added from a photo of produce.

| Field | Stored form | Meaning |
| --- | --- | --- |
| id | UUID<br>required<br>PK | UUID identifying the event. |
| model_version | VARCHAR(40)<br>required<br>CHECK | Version of the model that ran on the device, such as `produce-v1`. |
| suggested_label | VARCHAR(60)<br>required<br>CHECK | The model's top label: a species, or `other` ("not found"). |
| confidence | NUMERIC(5,4)<br>required<br>CHECK 0 to 1 | The model's probability for that label. |
| chosen_produce_item_id | UUID<br>optional<br>FK → produce_items.id / delete SET NULL | Produce item the shopper confirmed; its species against `suggested_label` tells whether the top answer was accepted. |
| recorded_on | DATE<br>required | UTC day of the line. |

- No user, session, cart line, or photo is stored. Only the day is kept, so a row cannot be joined
  back to a cart line by its time.
- Application rule: `captureFeedback` requires `entryMethod = PRODUCE_CAMERA`; otherwise the line
  is rejected with 400 `INVALID_CART_ITEM`. A line without a `produceSlug` (the shopper renamed the
  item) records the event with `chosen_produce_item_id` null: a rejected suggestion.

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
| Activity timestamp | A shopping session always has a `last_activity_at`. |

The source list-item reference on a checklist entry is optional and points to an existing list
item, but the foreign key does not prove that it came from the exact list selected by the session
or that both records belong to the same user. The application must validate that provenance.
The database also does not validate unit dimension or selling-mode compatibility, calculate
quantitative checklist fulfillment, or run the complete substitution use case. Those operations
must use the domain rules above; applying or reversing a substitution must update both cart lines
and its audit row atomically.

The primary key makes a client-generated ID unique across all users, but it cannot tell a retry
from a collision. The application checks, under the session lock (cart lines) or the user lock
(session start), that a reused ID belongs to the same session and user before answering 200, and
it must check before saving: an entity with an assigned ID is saved with a JPA merge, which would
overwrite an existing row with that ID.

## See also

- [Database overview](../mercado-database.md)
- [Identity and access](identity-and-access.md)
- [Reference data and measurements](reference-data.md)
- [Catalog and pricing](catalog-and-pricing.md)
- [Purchase history](purchase-history.md)
