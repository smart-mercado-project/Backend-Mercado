# Domain: catalog and pricing

[Back to the database overview](../mercado-database.md)

This domain gives identity to sellable presentations and records price evidence. Product represents
the commercial concept; SKU represents a specific presentation. Price belongs to a contextual
observation, not to Product or SKU as a permanent value.

## Domain map

| Table | Concept | Relationships |
| --- | --- | --- |
| products | Commercial concept | May have one Category and groups SKUs |
| skus | Specific sellable presentation | Belongs to Product and may reference units |
| product_identifiers | Recognition code | One or more codes may point to an SKU |
| comparison_groups | Common comparison basis | Defines the comparison unit |
| sku_comparison_measures | Presentation-specific measure | Connects SKU, group, quantities, and units |
| price_observations | Time-based price evidence | Requires SKU; records optional store and user authorship |
| external_catalog_sources | External catalog and its attribution terms | Registered by a provider adapter; SKUs may refer to it |
| external_catalog_lookups | Latest external answer for one GTIN | One row per source and GTIN; may point to the SKU it produced |

```mermaid
erDiagram
    CATEGORIES o|--o{ PRODUCTS : classifies
    PRODUCTS ||--o{ SKUS : groups
    SKUS ||--o{ PRODUCT_IDENTIFIERS : identified_by
    MEASUREMENT_UNITS o|--o{ SKUS : package_contents
    MEASUREMENT_UNITS ||--o{ COMPARISON_GROUPS : denominator
    SKUS ||--o{ SKU_COMPARISON_MEASURES : measured_in
    COMPARISON_GROUPS ||--o{ SKU_COMPARISON_MEASURES : defines_basis
    SKUS ||--o{ PRICE_OBSERVATIONS : receives
    STORES o|--o{ PRICE_OBSERVATIONS : observed_at
    USERS ||--o{ PRICE_OBSERVATIONS : recorded_by
    MEASUREMENT_UNITS ||--o{ PRICE_OBSERVATIONS : price_basis
    EXTERNAL_CATALOG_SOURCES o|--o{ SKUS : supplied
    EXTERNAL_CATALOG_SOURCES ||--o{ EXTERNAL_CATALOG_LOOKUPS : answered
    SKUS o|--o{ EXTERNAL_CATALOG_LOOKUPS : produced
```

An end at `o|` means a relationship is optional on that side; `o{` means zero or many. Thus a
Product can be uncategorized, a SKU may have no identifier, and an observation may have no known
store. Each price observation still requires exactly one SKU, unit basis, and user author in
the current stored model.

## products — commercial concept

Product groups presentations that belong to the same commercial concept. One coffee product may
group SKUs of 250 g, 500 g, and 1 kg. Instant coffee and roasted ground coffee may be different
Products even when their names or brands are similar.

**One row represents:** one commercial concept. Its name and optional category describe the
concept shared by its presentations; package size belongs to each SKU.

| Field | Stored form | Meaning |
| --- | --- | --- |
| id | UUID<br>required<br>PK | UUID identifying the commercial concept. |
| name | VARCHAR(200)<br>required | Canonical product name. |
| brand | VARCHAR(120)<br>optional | Optional brand as text; a separate brand entity is outside the current core. |
| category_id | UUID<br>optional<br>FK → categories.id / delete RESTRICT | Optional direct category for the product. |
| created_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the concept was created. |
| updated_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the concept was last changed. |

Product is the commercial concept; SKU is its sellable presentation. The current core does not
create separate Brand, Manufacturer, or Package tables. The direct category may be absent while
the record is being enriched.

## skus — sellable presentation

SKU represents the presentation a person can select: variant, contents, selling mode, and catalog
state. A Product may have multiple presentations. Each SKU belongs to one Product.

**One row represents:** one sellable presentation of exactly one Product, such as a fixed 500 g
package or loose bananas sold by weight.

| Field | Stored form | Meaning |
| --- | --- | --- |
| id | UUID<br>required<br>PK | UUID identifying the presentation. |
| product_id | UUID<br>required<br>FK → products.id / delete RESTRICT | Product to which the presentation belongs. |
| variant | VARCHAR(160)<br>optional | Optional flavor, intensity, type, or another useful variant. |
| package_quantity | NUMERIC(18, 6)<br>optional | Contents of a fixed package, when known. |
| package_unit_id | UUID<br>optional<br>FK → measurement_units.id / delete RESTRICT | Unit for package contents; paired with package_quantity. |
| selling_mode | VARCHAR(24)<br>required | FIXED_PACKAGE, WEIGHT, VOLUME, or UNIT. |
| catalog_status | VARCHAR(16)<br>required | CANONICAL or PROVISIONAL. |
| external_source_code | VARCHAR(40)<br>optional<br>FK → external_catalog_sources.code / delete RESTRICT | External catalog that supplied the presentation; absent when a shopper created it. |
| created_by_user_id | UUID<br>optional<br>FK → users.id / delete SET NULL | Shopper who registered the presentation for an unknown barcode; absent for external catalog SKUs. |
| image_url | TEXT<br>optional | Optional image reference, subject to its license, attribution, and data quality. |
| active | BOOLEAN<br>required<br>default TRUE | Indicates whether the presentation may be selected in new flows. |
| created_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the presentation was created. |
| updated_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the presentation was last changed. |

### Selling mode and contents

| Mode | Example | Quantity recorded in a purchase |
| --- | --- | --- |
| FIXED_PACKAGE | Coffee in a 500 g package | Number of packages; contents come from the SKU |
| WEIGHT | Loose bananas | Actual mass, such as 0.738 kg |
| VOLUME | Liquid sold by volume | Actual selected volume |
| UNIT | Individual item | Count of units |

- package_quantity and package_unit_id form a pair: both are present or both are absent.
- FIXED_PACKAGE requires known contents for content-based comparison.
- PACKAGE is not synonymous with UNIT; the relationship depends on the SKU.
- Fractional quantity is appropriate only for modes and units that allow it.
- Basic package contents belong to SKU. Nested multipacks and logistics detail remain outside the
  current model until a demonstrated need exists.

### Catalog state

CANONICAL means accepted by Mercadô's operational catalog; it does not mean officially certified
by the manufacturer or GS1. PROVISIONAL allows reuse of a record with incomplete evidence, such as
a valid barcode paired with data entered by a person.

External catalog data is evidence and may be incomplete or wrong. A reviewed correction must not
be silently overwritten by a later synchronization. Promotion from PROVISIONAL
to CANONICAL depends on validating the identifier, description, package unit, and conflicts.

### External catalog boundary

The catalog core does not depend on a specific external provider. It defines one port: given a
validated GTIN, a provider adapter returns either nothing or a provider-neutral product description
expressed in Mercadô's own vocabulary: name, brand, variant, package contents with a Mercadô unit
code, a Mercadô category slug, an optional image reference, the source code, and the raw payload.
Provider-specific identifiers, taxonomies, and transport details stay inside the adapter, so a
compatible adapter can replace it the way a database driver is replaced.

The core decides when to call the port. A lookup reads the local catalog first, then the cached
negative answers, and only then the provider. A product returned by the provider becomes a
PROVISIONAL SKU with `external_source_code` set. Provider failures never fail the lookup: the
shopper continues with manual entry.

### Shopper-registered SKUs

When no catalog knows a scanned barcode, the shopper's manual entry registers a shared,
PROVISIONAL SKU with that barcode and `created_by_user_id` set. The next scan of the code, by any
shopper, finds it. The record carries no price: prices stay on the cart line and in the shopper's
private price observations. A SKU has one origin: an external source or a shopper, never both. A
shopper-registered SKU is not overwritten by a later external answer for the same barcode.

| Provider data | Use in Mercadô |
| --- | --- |
| Name, brand, and variant | Initial Product name, brand, and SKU variant. |
| Package contents | Used only when the adapter can express them with a known Mercadô unit. |
| Barcode | ProductIdentifier after GTIN validation in the core. |
| Category slug | Product.category_id when the slug exists and is active; otherwise unset. |
| Image reference | Optional, subject to the source's image license. |
| Any price | Never used. A catalog record never supplies a shopping price. |

### Current provider: Open Facts

The configured adapter uses the Open Facts family of open databases: Open Food Facts, Open Beauty
Facts, Open Pet Food Facts, and Open Products Facts. Together they cover the food, personal care,
pet, and household items found in a supermarket. The adapter registers each database as an external
catalog source and maps its category tags to Mercadô slugs. Open Prices data is not used.

Open Facts data keeps its license terms after it is stored:

- The databases are licensed under the Open Database License (ODbL), and their individual contents
  under the Database Contents License. Interfaces that show Open Facts-derived data must attribute
  the source, and a derivative database built from those records carries ODbL share-alike
  obligations.
- Product images are licensed under Creative Commons Attribution-ShareAlike and may contain
  third-party graphical elements subject to their own rights.
- Shopper data, such as lists, carts, purchases, and price observations, is not derived from Open
  Facts. `skus.external_source_code` identifies which catalog rows carry these obligations.

## product_identifiers — identifiers

An identifier is a text key associated with a presentation. It helps look up an SKU; it is not a
source of product description, contents, price, or inventory.

**One row represents:** one identifier-to-SKU association. The text value is kept as supplied so
leading zeroes remain data.

| Field | Stored form | Meaning |
| --- | --- | --- |
| id | UUID<br>required<br>PK | UUID identifying the association. |
| sku_id | UUID<br>required<br>FK → skus.id / delete RESTRICT | SKU recognized by the code. |
| type | VARCHAR(16)<br>required | GTIN_8, GTIN_12, GTIN_13, or GTIN_14. |
| value | VARCHAR(14)<br>required | Code as received, preserving leading zeroes. |
| normalized_value | VARCHAR(14)<br>required | Canonical 14-digit representation for lookup and deduplication. |
| created_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the identifier was associated. |

### Rules and limits

- Keep GTIN as text, never as a number, so leading zeroes are preserved.
- Validate length, numeric form, and check digit in the flow that accepts the identifier.
- The same normalized global GTIN must not point to competing SKUs.
- An SKU may have multiple identifiers and does not require a barcode.
- Scale, bakery, or checkout codes are not automatically GTINs. If a code depends on a store, its
  scope must include that store before global uniqueness is applied.

ProductIdentifier is separate from product data. A canonical normalized representation supports
deduplication while the original code remains available.

## comparison_groups — comparison bases

ComparisonGroup answers: “By which common unit can these presentations be compared?” Conceptual
examples include price per kg, litre, wash, or metre.

**One row represents:** one comparison basis and its denominator unit. It does not state that every
SKU has a valid measure for that basis.

| Field | Stored form | Meaning |
| --- | --- | --- |
| id | UUID<br>required<br>PK | UUID identifying the group. |
| name | VARCHAR(160)<br>required | Comparison label. |
| comparison_unit_id | UUID<br>required<br>FK → measurement_units.id / delete RESTRICT | Unit used as the common denominator. |
| active | BOOLEAN<br>required<br>default TRUE | Indicates whether the group may be used in new comparisons. |
| created_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the group was created. |
| updated_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the group was last changed. |

The baseline seeds two groups: “Price per kilogram” (KG) and “Price per litre” (L).

Category and ComparisonGroup are different. A category organizes and filters; a group allows
comparison only when reliable equivalence data exists. A Product does not have one unique group:
one presentation may participate in several comparisons, while another presentation may lack
sufficient measurements.

## sku_comparison_measures — SKU measures in a group

A measure belongs to the presentation, not to the category or Product. It describes equivalence
between a reference quantity of the SKU and a quantity in the group's unit.

| Field | Stored form | Meaning |
| --- | --- | --- |
| id | UUID<br>required<br>PK | UUID identifying the measure. |
| sku_id | UUID<br>required<br>FK → skus.id / delete RESTRICT | Measured presentation. |
| comparison_group_id | UUID<br>required<br>FK → comparison_groups.id / delete RESTRICT | Group in which the measure is valid. |
| reference_quantity | NUMERIC(18, 6)<br>required | Reference quantity of the SKU. |
| reference_unit_id | UUID<br>required<br>FK → measurement_units.id / delete RESTRICT | Unit for the reference quantity. |
| comparison_quantity | NUMERIC(18, 6)<br>required | Equivalent quantity in the group's denominator. |
| comparison_unit_id | UUID<br>required<br>FK → comparison_groups.comparison_unit_id / delete RESTRICT | Comparison unit, which must match the unit configured for the group. |

Reference and comparison quantities must be positive. At most one measure is defined for each
SKU and group.

**One row represents:** the declared equivalence for one SKU in one comparison group. For
example, the measure could state that one reference package of 500 g corresponds to 0.5 kg in a
per-kilogram group.

This explicit reference basis is the comparison contract. A stored measure states exactly how a
known quantity of one SKU corresponds to a quantity in a ComparisonGroup; it does not authorize
conversions to unrelated dimensions or infer a measure for another SKU.

### Mathematical boundary

Comparing prices on a common basis requires a valid conversion between the observation basis and
the SKU measure. G and KG can be converted; KG and litres have no universal conversion. WASH and
SERVING require a specific, reliable measure. If it is missing, comparison on that basis must be
rejected or shown as unavailable.

Normalized price and outlay answer different questions. A more efficient package per kg may
require more sealed units and create a larger outlay for the desired quantity. A comparison result
can be calculated without permanent storage; choosing an option changes the cart only after
confirmation.

## price_observations — price observations

PriceObservation is a time-based price event for a known SKU. It is neither a permanent product
attribute nor a guarantee that the value is still available.

**One row represents:** one recorded price statement for one SKU, at one observation time, in one
explicit quantity/unit basis. Store context is optional; each observation has one required user
author.

| Field | Stored form | Meaning |
| --- | --- | --- |
| id | UUID<br>required<br>PK | UUID identifying the observation. |
| sku_id | UUID<br>required<br>FK → skus.id / delete RESTRICT | SKU to which the price refers. |
| store_id | UUID<br>optional<br>FK → stores.id / delete RESTRICT | Optional store where the price was observed. |
| amount | NUMERIC(14, 2)<br>required | Nonnegative monetary value, represented as a decimal. |
| basis_quantity | NUMERIC(18, 6)<br>required | Quantity to which the amount applies; must be positive. |
| basis_unit_id | UUID<br>required<br>FK → measurement_units.id / delete RESTRICT | Unit for the stated price basis. |
| observed_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time to which the price refers. |
| source | VARCHAR(24)<br>required | USER_INPUT or OCR_CONFIRMED. |
| created_by_user_id | UUID<br>required<br>FK → users.id / delete RESTRICT | User that recorded or confirmed the observation. |
| created_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the event was recorded. |

### Price semantics

| Example | Interpretation |
| --- | --- |
| amount 13.90; basis_quantity 1; unit PACKAGE | 13.90 per package |
| amount 6.99; basis_quantity 1; unit KG | 6.99 per kilogram |

- A manual item without an SKU does not create a canonical price observation; its price remains on
  the CartItem and later on the PurchaseLine snapshot.
- Reopening an old purchase does not create a new observation. Confirming a current price creates
  a new event.
- OCR provides a candidate. Human confirmation is required before it becomes operationally
  trusted.
- An old price may be shown as the last observed value with its date, never as a guaranteed
  current price without confirmation.
- The basis must be compatible with the SKU unit before it can support a comparison.
- Mercadô must not invent a price from an external average or promise current savings from stale or
  context-free data.

### Example: identify and compare two package sizes

Consider a commercial Product called “Ground coffee”. It has two SKUs: one fixed package with
500 g of contents and another fixed package with 1 kg. Each SKU may have its own identifier. A
price observation for the 500 g SKU records BRL 8.00 per PACKAGE; an observation for the 1 kg SKU
records BRL 14.00 per PACKAGE. The observation date and, if known, store belong to each separate
event.

The arithmetic yields BRL 16.00/kg for the 500 g package and BRL 14.00/kg for the 1 kg package,
provided package contents and the price basis can be converted reliably to the same comparison
unit. The lower normalized price does not mean the shopper spends less at checkout: buying one
1 kg package costs BRL 14.00, while one 500 g package costs BRL 8.00.

### Authorship and privacy

Every PriceObservation has a required `created_by_user_id`. An observation is private to that user
in the MVP; recording authorship does not publish or share the price. This rule keeps personal
price history separate from the shared catalog. See [Identity and access](identity-and-access.md).

## external_catalog_sources — external catalogs

An ExternalCatalogSource names one external catalog and the attribution its data requires. The
active provider adapter registers its sources when the application starts. Rows remain after an
adapter is replaced, so SKUs created from an earlier provider keep their attribution.

**One row represents:** one external catalog, such as one Open Facts database, identified by a
stable lowercase code.

| Field | Stored form | Meaning |
| --- | --- | --- |
| code | VARCHAR(40)<br>required<br>PK | Stable lowercase code chosen by the adapter, such as `open-food-facts`. |
| display_name | VARCHAR(120)<br>required | Name shown in attribution, such as “Open Food Facts”. |
| license_name | VARCHAR(120)<br>optional | License that governs the source's data. |
| license_url | TEXT<br>optional | Link to the license text. |
| attribution_url | TEXT<br>optional | Link to the source, shown with the attribution. |
| created_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the source was first registered. |
| updated_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the registration was last updated. |

## external_catalog_lookups — external answers

An ExternalCatalogLookup stores the latest answer one external source gave for one GTIN. A FOUND
answer keeps the raw payload as evidence, so the adapter can map it again without another request.
NOT_FOUND and ERROR answers let the core avoid repeating requests for a configured period.

**One row represents:** the most recent answer from one source for one normalized GTIN.

| Field | Stored form | Meaning |
| --- | --- | --- |
| id | UUID<br>required<br>PK | UUID identifying the stored answer. |
| source_code | VARCHAR(40)<br>required<br>FK → external_catalog_sources.code / delete RESTRICT | Source that answered. |
| normalized_gtin | VARCHAR(14)<br>required | 14-digit GTIN that was requested. |
| result | VARCHAR(16)<br>required | FOUND, NOT_FOUND, or ERROR. |
| payload | JSONB<br>optional | Raw provider response; required when result is FOUND. Its structure belongs to the adapter. |
| source_modified_at | TIMESTAMP(6) WITH TIME ZONE<br>optional | Time the source last changed the record, when it reports one. |
| fetched_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the answer was received. |
| sku_id | UUID<br>optional<br>FK → skus.id / delete SET NULL | SKU created or updated from this answer. |

The core treats the payload as opaque. Only the adapter that wrote it interprets its structure.

## What the database guarantees

| Guarantee | Effect |
| --- | --- |
| Product-to-SKU reference | A SKU must point to an existing Product. A Product may have no SKU yet. |
| SKU package contents | Package quantity and unit are both present or both absent; quantity must be positive; FIXED_PACKAGE requires contents. |
| External source reference | A SKU can name only a registered external catalog source. |
| Single SKU origin | A SKU cannot have both an external source and a shopper author. |
| One lookup per source and GTIN | An external source has at most one stored answer for a normalized GTIN; a FOUND answer keeps its payload. |
| Identifier format and uniqueness | The database checks allowed GTIN lengths, numeric text, normalized 14-digit form, and global uniqueness of the normalized value. It does not validate the GTIN check digit. |
| Measure uniqueness and group unit | One measure per SKU/group; quantities must be positive; its comparison unit must match the unit configured on the group. |
| Price shape | Amount cannot be negative, basis quantity must be positive, source is from the allowed set, and required SKU/unit/user references must exist. |
| Observation source consistency | A cart line that cites a price observation must also cite the same SKU as that observation. |

The service must validate identifier check digits, unit dimensions, selling-mode compatibility,
and whether evidence is strong enough for a comparison. These are not all guaranteed by the
foreign keys. It must also filter price-observation reads by `created_by_user_id`; the foreign key
records authorship but does not implement read authorization.

## Relationships to other domains

| Relationship | Meaning |
| --- | --- |
| Category → Product | Classifies the commercial concept; category may be absent. |
| MeasurementUnit → SKU | Describes package contents when applicable. |
| MeasurementUnit → ComparisonGroup | Defines that group's common denominator. |
| SKU → PriceObservation | One presentation may have many observations at different times or contexts. |
| Store → PriceObservation | Optional event context; it does not imply store inventory. |
| User → PriceObservation | Each observation has one author and remains private to that user in the MVP. |
| SKU → CartItem/PurchaseLine | The reference may be absent so manual items can be entered and retained in history. |

## See also

- [Database overview](../mercado-database.md)
- [Reference data and measurements](reference-data.md)
- [Planning and active shopping](planning-and-shopping.md)
- [Purchase history](purchase-history.md)
