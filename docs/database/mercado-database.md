# Mercadô database — data model

This document is the entry point for the data model. Use the domain pages for entity fields, keys,
and rules; the catalog, active-shopping, and purchase-history pages also trace their API data flows.

The model describes the entities, references, invariants, and data lifecycle that shape Mercadô.
The API reference describes how clients invoke operations over this model.

## Model conventions

Each domain page owns the explanation for its tables; this overview explains cross-domain
relationships. A table's **row meaning** states what one row represents; its field reference states
the stored type, whether the value is required, and any key or reference.

The pages distinguish database guarantees from application responsibilities:

| Kind | Meaning |
| --- | --- |
| **Database guarantee** | A primary key, foreign key, unique rule, check, or index definition rejects a specific invalid stored state. |
| **Application responsibility** | A service operation must validate or coordinate the rule; a foreign key alone does not guarantee it. |

Cardinality describes how many related rows a relationship permits. A `1 → 0..N` ownership
relationship allows an owner with no dependents, while every dependent row has exactly one owner.
Diagrams show the relationship and its cardinality; the prose calls out stricter business rules
when the database structure alone does not enforce them.

Field references also show foreign-key deletion behavior: `RESTRICT` blocks deletion while the
reference exists, `CASCADE` deletes dependent rows, and `SET NULL` clears an optional reference.
When a row contains a snapshot, clearing its source link does not itself erase the copied values.

## Product scope

Mercadô is a B2C app that supports decisions while shopping at supermarkets and markets. Its
domain model connects catalog identity, reusable shopping intent, an active trip and cart, price
evidence, and completed purchase history. Cart totals, budget indicators, and normalized prices
support the shopper's decisions; the shopper chooses the product.

The app supports the shopper's decision; the shopper remains responsible for the choice. A
budget is an informational ceiling and may be exceeded. The model does not represent payment,
commercial orders, reliable store inventory, or a guaranteed current price. A store may be
unknown. External catalogs can help identify products through replaceable adapters but do not
replace Mercadô's internal identity and history.

## End-to-end flow

This overview follows data from trip creation through cart changes and purchase completion to
historical reads. Catalog lookup is optional; the domain pages explain each relationship and rule.

![High-level API and database flow](../diagrams/database-flow.svg)

## Essential vocabulary

| Concept | Meaning in Mercadô |
| --- | --- |
| User | Authenticated identity with a name and default-budget preference that owns personal shopping data. |
| Product | Commercial concept that may group multiple sellable presentations. |
| SKU (Stock Keeping Unit) | The catalog record for one specific, selectable product presentation. A Product is the broader commercial concept; the SKU distinguishes the form the shopper can choose. A barcode is a separate identifier that can resolve to it. |
| GTIN (Global Trade Item Number) | A standardized trade-item identifier commonly encoded in a retail barcode. Mercadô uses it to look up a catalog presentation; it is not a product description or price. |
| Identifier | A code used to look up a SKU. The barcode's GTIN is one kind of identifier; it does not itself contain a name or price. |
| Category | Classification for navigation and analysis; it does not prove that two items are comparable. |
| Comparison group | A common functional basis for comparing SKUs when supported by reliable measurements. |
| Price observation | A fact tied to a SKU, amount, quantity basis, observation time, and required user author; store context is optional. It is not a master price. |
| Shopping list | Reusable intent that may contain generic items or items linked to the catalog. |
| Checklist item | A contextual copy of a planned item for one shopping session. |
| Shopping session | A shopping trip with an optional budget, list, and store, plus a mutable cart and trip-specific checklist. |
| Cart item | A selected line; it may or may not have an SKU and preserves the data used for that session. |
| Purchase | The record of a completed session and the lines actually recorded. |
| Snapshot | A copy of data in the context of a decision, so later changes do not rewrite the past. |
| Push device | An app installation registered to receive push notifications, identified by its FCM token. |

## How the domains connect

| Domain | Entities and role | Main connections |
| --- | --- | --- |
| Identity and access | User, pending registrations, authentication sessions, and refresh tokens | The user owns lists, shopping sessions, and purchases. Price authorship has its own privacy rule. |
| Reference data | Dimensions, units, stores, and the seeded category taxonomy | Units give quantities meaning. Categories classify products. Stores contextualize prices and purchases. |
| Catalog and pricing | Products, SKUs, identifiers, comparison groups and measures, price observations, external catalog sources and lookups | Product groups SKUs; identifiers resolve SKUs. Comparison measures express a presentation-specific equivalence within a shared basis; observations record dated price evidence. |
| Planning and active shopping | Lists, planned items, sessions, checklist, cart, substitutions, the produce reference list, and produce capture events | A reusable list seeds trip-specific checklist intent; cart lines record selected items and may link to checklist entries or name a produce item. Substitutions connect two lines in the same trip. Capture events record the produce model's answers apart from any user or line. |
| Notifications | Push devices | A user may register several devices to receive push notifications; an idle shopping session triggers one reminder to them. |
| Purchase history | Purchase and purchase lines | A completed session produces a purchase whose lines preserve the recorded data. |

Domain reference pages: [Identity and access](domains/identity-and-access.md),
[Reference data](domains/reference-data.md), [Catalog and pricing](domains/catalog-and-pricing.md),
[Planning and active shopping](domains/planning-and-shopping.md),
[Notifications](domains/notifications.md) and
[Purchase history](domains/purchase-history.md). Each page includes the relevant runtime flow and
SVGs; the diagrams are illustrations of those domain descriptions.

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

## Relational model

The cardinalities below describe relationships permitted by the database. Domain pages explain
the business meaning, validation responsibilities, and data movement for each relationship.

## Relationships that define the model

| Source | Cardinality | Relationship | Target | Interpretation |
| --- | --- | --- | --- | --- |
| User | 1 → 0..N | owns | Shopping sessions | Each session has one user owner. |
| User | 1 → 0..N | owns | Shopping lists | Each list has one user owner. |
| User | 1 → 0..N | registers | Push devices | Each device token belongs to one user. |
| Category | 1 → 0..N | classifies | Products | A Product has zero or one direct category. |
| Product | 1 → 0..N | groups | SKUs | Each SKU belongs to one Product. |
| SKU | 1 → 0..N | is identified by | Product identifiers | An SKU may have multiple codes or none. |
| SKU | 1 → 0..N | has | Comparison measures | Each measure maps a reference quantity of this presentation to a shared comparison basis. |
| SKU | 1 → 0..N | receives | Price observations | Each observation records a dated price statement with an explicit quantity/unit basis and author. |
| Shopping list | 1 → 0..N | contains | Shopping list items | A list holds reusable generic or catalog-linked intent. |
| Shopping session | 1 → 0..N | instantiates | Session list items | Each checklist item is a trip-specific snapshot of planned intent. |
| Shopping session | 1 → 0..N | contains | Cart items | Each cart line belongs to one session. |
| Session list item | 1 → 0..N | may be linked to | Cart items | A cart line can identify the planned entry it fulfills in that trip. |
| Cart item | 0..1 → 0..N | may cite | Price observation | A cited observation explains a cart line's price source; the line snapshot remains authoritative for the trip. |
| Shopping session | 1 → 0..1 | produces on completion | Purchase | A source session can produce at most one purchase; completion rules are described in Purchase History. |
| Purchase | 1 → 0..N | contains | Purchase lines | Each line belongs to one purchase; a completed purchase contains at least one eligible recorded line. |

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
| Push device and authentication session | A device token receives notifications; an authentication session authorizes API access. Logging out from every device deletes the tokens; logging out of one device does not unless the app removes its token. |

## Cross-domain rules

### Identity and ownership

Lists, sessions, and purchases are personal data owned by a user. Authorization must be checked
at the domain boundary; possession of an identifier is not proof of access. A PriceObservation is
private to the user who recorded it.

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

Active cart total, remaining budget, budget usage, per-line comparable price, and checklist
fulfillment are derived from the relevant session lines and measurement rules. A normalized unit
price establishes a shared basis for comparing presentations; line outlay uses the selected
quantity. Do not present derived values as persisted facts; purchase history snapshots the selected
amounts and line totals at completion.
