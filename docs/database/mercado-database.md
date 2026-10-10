# Mercadô — database model

This document explains the Mercadô data model: the concepts it represents, how they relate, and
the decisions that guide their use. The domain pages describe the fields and rules of each group
of entities.

This material describes the domain. It does not document schema-change history, deployment
commands, or infrastructure decisions.

## Model conventions

Each domain page owns the detailed explanation for its tables. The overview follows a shopper's
journey and explains the links that cross domains. A table's **row meaning** states what one row
represents; its field reference states the stored type, whether the value is required, and any key
or reference. Domain examples use fictional values to make the relationships concrete.

The pages distinguish database guarantees from application responsibilities:

| Kind | Meaning |
| --- | --- |
| **Database guarantee** | A primary key, foreign key, unique rule, check, or index definition rejects a specific invalid stored state. |
| **Application responsibility** | A service operation must validate or coordinate the rule; a foreign key alone does not guarantee it. |

Cardinality describes the allowed number of related rows. For example, “one user to zero or
many lists” means a user can have no lists yet, while every saved list has exactly one owner.
Diagrams show the relationship and its cardinality; the prose calls out stricter business rules
when the database structure alone does not enforce them.

Field references also show foreign-key deletion behavior: `RESTRICT` blocks deletion while the
reference exists, `CASCADE` deletes dependent rows, and `SET NULL` clears an optional reference.
When a row contains a snapshot, clearing its source link does not itself erase the copied values.

## Product scope

Mercadô is a B2C app that supports decisions while shopping at supermarkets and markets. A person
can plan a list, start a shopping session, select catalog products or record free-form items,
enter prices, track the cart total, compare alternatives when the data supports a valid comparison,
and review completed purchases.

The app supports the shopper's decision; the shopper remains responsible for the choice. A
budget is an informational ceiling and may be exceeded. The model does not represent payment,
commercial orders, reliable store inventory, or a guaranteed current price. A store may be
unknown. An external catalog, currently the Open Facts databases, can help identify products
through a replaceable adapter but does not replace Mercadô's internal identity and history.

## Essential vocabulary

| Concept | Meaning in Mercadô |
| --- | --- |
| User | Authenticated identity that owns a profile and personal shopping data. |
| Product | Commercial concept, such as a coffee variety, that may group sellable presentations. |
| SKU | A specific presentation of a product, such as a 500 g package or a single unit. |
| Identifier | A code used to look up a SKU. A barcode does not itself contain a name or price. |
| Category | Classification for navigation and analysis; it does not prove that two items are comparable. |
| Comparison group | A common functional basis for comparing SKUs when supported by reliable measurements. |
| Price observation | A fact tied to a SKU, amount, quantity basis, observation time, and required user author; store context is optional. It is not a master price. |
| Shopping list | Reusable intent that may contain generic items or items linked to the catalog. |
| Checklist item | A contextual copy of a planned item for one shopping session. |
| Shopping session | An in-progress purchase with an optional budget, checklist, and mutable cart. |
| Cart item | A selected line; it may or may not have an SKU and preserves the data used for that session. |
| Purchase | The record of a completed session and the lines actually recorded. |
| Snapshot | A copy of data in the context of a decision, so later changes do not rewrite the past. |

## How the domains connect

| Domain | Entities and role | Main connections |
| --- | --- | --- |
| Identity and access | User, profile, authentication sessions, and refresh tokens | The user owns lists, shopping sessions, and purchases. Price authorship has its own privacy rule. |
| Reference data | Dimensions, units, stores, and the seeded category taxonomy | Units give quantities meaning. Categories classify products. Stores contextualize prices and purchases. |
| Catalog and pricing | Products, SKUs, identifiers, comparison groups and measures, price observations, external catalog sources and lookups | Products group SKUs; identifiers resolve SKUs; measures and observations support comparison and choice; an external catalog adapter can supply new SKUs. |
| Planning and active shopping | Lists, planned items, sessions, checklist, cart, and substitutions | A list can seed a session; the session receives copies of planned items and contains cart lines. |
| Purchase history | Purchase and purchase lines | A completed session produces a purchase whose lines preserve the recorded data. |

Detailed pages: [Identity and access](domains/identity-and-access.md),
[Reference data](domains/reference-data.md), [Catalog and pricing](domains/catalog-and-pricing.md),
[Planning and active shopping](domains/planning-and-shopping.md), and
[Purchase history](domains/purchase-history.md).

## Data representation

| Data | Representation and meaning |
| --- | --- |
| Identifiers | UUIDs; table pages name the key and its owner. |
| Currency amounts | Exact decimal values with two fractional digits; initial currency is BRL. |
| Quantities | Exact decimal values with up to six fractional digits. |
| Unit conversion factors | Exact decimal values with up to twelve fractional digits. |
| Timestamps | Time-zone-aware instants. |
| Enum-like values | Stable uppercase strings; each domain page lists its values. |
| Optional fields | A field marked optional may be absent. Paired quantity/unit fields must be present or absent together. |

## Data journey

The sequence below describes the intended data flow through the model. It explains the domain
records; it is not a claim that business endpoints already implement these operations.

1. A user may have a profile with preferences such as a default budget.
2. The catalog associates a category with a Product. Each SKU describes a specific presentation
   and may have identifiers, comparison measures, and price observations.
3. A list records intent. Its items may refer to SKUs or remain generic.
4. When shopping starts, a session may receive a list and a budget. Its checklist stores a copy of
   each item's name and optional planned quantity/unit, plus an optional link to the source item.
   Other list edits do not change those stored snapshot values.
5. The shopper chooses what enters the cart. A line records quantity, unit, amount, price basis,
   and the snapshots needed for that session, even when no SKU is recognized.
6. A substitution records a decision involving two lines in the same active shopping context;
   the comparison that precedes the choice does not need to be stored.
7. On completion, relevant session and line data become purchase history. Future catalog edits
   should not change that purchase.

### Worked example: a manual item from list to history

Suppose Ana plans to buy 2 kg of tomatoes. Her reusable list item has the name “tomatoes”, a
planned quantity of 2, and the unit KG; it has no `sku_id` because she has not chosen a specific
presentation. When she starts shopping, the session keeps that intent in its own checklist. The
checklist is a session record, so later edits to the reusable list do not rewrite this trip.

Ana does not find a suitable catalog entry. She adds a manual cart line with the snapshot name
“tomatoes”, quantity 2 KG, and price 7.50 BRL per 1 KG. Its line outlay is 15.00 BRL. The cart
line does not create a `price_observations` row because that table describes prices for known
SKUs. At completion, the purchase line preserves the manual name, quantity, unit, price basis,
and line total even though `sku_id` remains absent.

This example crosses `shopping_list_items`, `shopping_sessions`, `session_list_items`, `cart_items`,
`purchases`, and `purchase_lines`. The same flow works with a catalog SKU; in that case the cart
line may also reference the SKU and a price observation that supports its selected price.

```mermaid
flowchart LR
    User -->|owns reusable intent| ShoppingList
    ShoppingList --> ShoppingListItem
    ShoppingList -->|may start| ShoppingSession
    ShoppingSession --> SessionListItem
    ShoppingSession --> CartItem
    SessionListItem -. may be linked to .-> CartItem
    CartItem -->|completion snapshot| PurchaseLine
    ShoppingSession -->|at most one completed record| Purchase
    Purchase --> PurchaseLine
    Product --> SKU
    SKU --> ProductIdentifier
    SKU --> PriceObservation
    SKU --> CartItem
    SKU --> PurchaseLine
    MeasurementUnit --> CartItem
    Store -. optional context .-> ShoppingSession
    Store -. optional context .-> PriceObservation
```

The diagram is a map, not a statement that every optional relationship must exist. The domain
pages give exact cardinalities, optionality, and rules for their own entities.

## Relationships that define the model

| Source | Cardinality | Relationship | Target | Interpretation |
| --- | --- | --- | --- | --- |
| User | 1 → 0..1 | has | Profile | The user may have no profile or one profile; a profile belongs to exactly one user. |
| User | 1 → 0..N | owns | Shopping sessions | Each session has one user owner. |
| User | 1 → 0..N | owns | Shopping lists | Each list has one user owner. |
| Category | 1 → 0..N | classifies | Products | A Product has zero or one direct category. |
| Product | 1 → 0..N | groups | SKUs | Each SKU belongs to one Product. |
| SKU | 1 → 0..N | is identified by | Product identifiers | An SKU may have multiple codes or none. |
| SKU | 1 → 0..N | has | Comparison measures | Measures are defined per SKU and comparison group. |
| SKU | 1 → 0..N | receives | Price observations | Each observation has one SKU, a basis, and an observation time. |
| Shopping list | 1 → 0..N | contains | Shopping list items | Each item belongs to one reusable list. |
| Shopping session | 1 → 0..N | instantiates | Session list items | Each checklist row belongs to one session; its source list item is optional. |
| Shopping session | 1 → 0..N | contains | Cart items | Each cart line belongs to one session. |
| Session list item | 1 → 0..N | may be linked to | Cart items | A planned quantity may be fulfilled by multiple active cart lines when their units can be compared reliably. |
| Cart item | 0..1 → 0..N | may cite | Price observation | The observation supports the price; the cart snapshot stores the value selected for this trip. |
| Shopping session | 1 → 0..1 | produces on completion | Purchase | The stored model allows at most one purchase per source session; completion rules are described in Purchase History. |
| Purchase | 1 → 0..N | contains | Purchase lines | Each line belongs to one purchase; the application completion operation requires an eligible nonempty set. |

## Distinctions that prevent domain errors

| Do not conflate | Why |
| --- | --- |
| Product and SKU | One is the commercial concept; the other is the selectable presentation. |
| Identifier and catalog record | A GTIN/barcode is a lookup key, not a universal source of description, contents, or price. |
| Category and comparison group | A navigation classification does not prove mathematical or functional equivalence. |
| Package unit and content unit | A package may contain several units; PACKAGE does not automatically convert to UNIT. |
| Normalized price and outlay | A lower price per kg or litre does not guarantee a lower total for the quantity actually bought. |
| List and cart | A list is intent; the cart records a choice made during shopping. |
| Shopping session and authentication session | One represents a shopping trip; the other represents authenticated access from a device. |
| Shopping session and purchase | A session is mutable while active; a purchase is a consolidated historical record. |
| Observed price and current price | A past value does not prove present availability or price. |
| Remaining budget and savings | Not spending the whole ceiling does not mean a substitution saved money. |

## Cross-domain rules

### Identity and ownership

Lists, sessions, and purchases are personal data owned by a user. Authorization must be checked
at the domain boundary; possession of an identifier is not proof of access. In the MVP, a
PriceObservation is private to the user who recorded it.

### Quantities and units

Dimensions represent measurable kinds; units represent values within a dimension. Direct
conversion is valid only within the same dimension. Mass and volume, for example, are not
interchangeable without a specific, reliable equivalence for that SKU.

### Monetary values

Monetary values use exact decimal representation. Calculate each line total with decimal
arithmetic, round it to two currency decimal places using HALF_UP, then sum the rounded line totals
for the cart and completed purchase. An observed price always has an explicit quantity/unit basis.

### Snapshots and history

Data used in a session or purchase must remain interpretable if the SKU, category, list, or
displayed unit changes later. A purchase records the line actually included, even if the item was
manual and had no SKU.

### Derived values

Active cart total, remaining budget, checklist fulfillment, and comparison results are calculations.
They should not be presented as persisted facts without a specific decision to retain them for
audit or history.
