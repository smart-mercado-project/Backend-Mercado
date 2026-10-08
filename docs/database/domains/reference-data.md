# Domain: reference data and measurements

[Back to the database overview](../mercado-database.md)

This domain maintains concepts shared by catalog, pricing, lists, and purchases. Dimensions and
units give quantities meaning. Categories organize navigation and analysis. Stores provide
context when known. These roles must not be conflated.

## Domain map

| Table | Concept | Main consumers |
| --- | --- | --- |
| measurement_dimensions | Measurable or semantic count | Units, product quantities, and comparison measures |
| measurement_units | Unit within a dimension | SKUs, lists, prices, cart, and history |
| stores | Opaque store reference | Price observations, sessions, and purchases |
| categories | Mercadô's own taxonomy | Products and categorized history |
| category_mappings | Mapping to an external classification | Catalog enrichment and import |

```mermaid
erDiagram
    MEASUREMENT_DIMENSIONS ||--o{ MEASUREMENT_UNITS : defines
    CATEGORIES o|--o{ CATEGORIES : parent_of
    CATEGORIES ||--o{ CATEGORY_MAPPINGS : receives
```

External consumers are listed after the table descriptions. This diagram focuses on the shared
reference records: units belong to one dimension, categories can form a hierarchy, and external
classification codes point to an internal category.

## measurement_dimensions — dimensions

A dimension groups units that can be converted using defined factors, without inventing
equivalences with other quantities.

**One row represents:** one kind of quantity, such as mass or volume. Units in different
dimensions cannot be converted by their factors alone.

| Field | Stored form | Meaning |
| --- | --- | --- |
| id | UUID<br>required<br>PK | UUID identifying the dimension. |
| code | VARCHAR(32)<br>required | Unique, stable code such as MASS, VOLUME, LENGTH, or COUNT. |

Reference dimensions also include PACKAGE_COUNT, WASH, and SERVING. WASH and SERVING are functional
counts: they represent a product presentation only when data for that SKU supports the measure.

## measurement_units — units

A unit expresses a quantity and specifies how it converts to the base unit of its own dimension.
The conversion factor must be positive. The base unit is designated explicitly rather than
inferred only from its name or symbol.

**One row represents:** one selectable unit within exactly one dimension. Its stored conversion
rule is `quantity in base units = quantity × factor_to_base`.

| Field | Stored form | Meaning |
| --- | --- | --- |
| id | UUID<br>required<br>PK | UUID identifying the unit. |
| dimension_id | UUID<br>required<br>FK → measurement_dimensions.id / delete RESTRICT | Dimension to which the unit belongs. |
| code | VARCHAR(32)<br>required | Code unique within the dimension, such as G, KG, ML, or L. |
| symbol | VARCHAR(16)<br>required | Display symbol or label, such as g, kg, or un. |
| factor_to_base | NUMERIC(24, 12)<br>required | Decimal factor for conversion to the dimensional base. |
| is_base | BOOLEAN<br>required<br>default FALSE | Indicates the unit designated as the dimension's base. |
| active | BOOLEAN<br>required<br>default TRUE | Indicates whether the unit may be selected in new records. |

### Reference units

| Dimension | Base unit | Other reference units | Conversion |
| --- | --- | --- | --- |
| MASS | G | KG | 1 KG = 1000 G |
| VOLUME | ML | L | 1 L = 1000 ML |
| LENGTH | M | CM | 1 M = 100 CM |
| COUNT | UNIT | — | Count of individual units |
| PACKAGE_COUNT | PACKAGE | — | Count of packages |
| WASH | WASH | — | Functional count per wash |
| SERVING | SERVING | — | Functional count per serving |

For example, `0.75 KG × 1000 = 750 G`. The same arithmetic cannot convert `0.75 L` into a mass:
that would require product-specific density or yield evidence, which the unit conversion table
does not contain.

### Conversion rules and limits

- Direct conversion between two units requires the same dimension.
- G and KG, ML and L, and M and CM are dimensionally convertible using their defined factors.
- PACKAGE is not automatically equivalent to UNIT: packages may contain different quantities.
- MASS does not convert generically to VOLUME. Density and yield depend on the product.
- WASH and SERVING must not be calculated approximately; they require a reliable measure for the
  specific presentation.
- A dimension can have at most one unit designated as its base. The reference set should provide
  one base unit for each dimension in use.

Dimensions and units are normalized. A conversion must be dimensionally valid before it can be
used for price, comparison, or quantity fulfillment.

## stores — store

Store is a minimal, optional reference. It does not represent a retail chain, branch, address,
inventory, or geographic location.

**One row represents:** one store identity that may be named when known. It does not imply that
Mercadô can query what the store currently has in stock.

| Field | Stored form | Meaning |
| --- | --- | --- |
| id | UUID<br>required<br>PK | UUID identifying the store. |
| display_name | VARCHAR(160)<br>optional | Optional display name. |
| created_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the reference was created. |

The same retail chain does not make two physical stores the same entity. Store may contextualize
a PriceObservation, ShoppingSession, or Purchase. When the store was not provided, the model
preserves that absence instead of fabricating one.

Store is an opaque, minimal reference. The current core does not model a retailer hierarchy, tax
ID, address, or geolocation.

## categories — internal taxonomy

Category organizes the catalog for navigation, filtering, and analysis. It answers “what is this
product?”; it does not establish whether two presentations are comparable.

**One row represents:** one node in Mercadô's internal category hierarchy. A root has no parent;
a child points to at most one parent.

| Field | Stored form | Meaning |
| --- | --- | --- |
| id | UUID<br>required<br>PK | UUID identifying the category. |
| parent_id | UUID<br>optional<br>FK → categories.id / delete RESTRICT | Optional parent category; absence indicates a root. |
| name | VARCHAR(120)<br>required | Display name. |
| slug | VARCHAR(140)<br>required | Stable, unique category identifier. |
| active | BOOLEAN<br>required<br>default TRUE | Indicates availability for new classification or navigation. |
| sort_order | INTEGER<br>required<br>default 0 | Display order among related categories. |
| created_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the category was created. |
| updated_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the category was last changed. |

### Relationships and rules

- The hierarchy is self-referencing: a category may have child categories.
- A category cannot be its own parent. Longer cycles must also be prevented.
- A Product has at most one direct category; ancestors are reached through the hierarchy.
- A category may be absent while the product awaits classification. Do not use “Other” as an
  invisible destination for unresolved data.
- Deactivating a category must not reclassify historical purchases.

An operational depth of up to three levels is a navigation guideline, not a persisted field or
confirmed structural limit.

## category_mappings — external mappings

A mapping connects an external code to a Mercadô category. GPC and NCM are evidence sources; they
do not replace the internal taxonomy.

**One row represents:** one association between an external taxonomy code and one internal
category. The same code may have an inactive historical mapping and a current active mapping.

| Field | Stored form | Meaning |
| --- | --- | --- |
| id | UUID<br>required<br>PK | UUID identifying the mapping. |
| taxonomy | VARCHAR(16)<br>required | External family: GPC or NCM. |
| external_code | VARCHAR(64)<br>required | Code within the declared taxonomy. |
| category_id | UUID<br>required<br>FK → categories.id / delete RESTRICT | Associated internal category. |
| active | BOOLEAN<br>required<br>default TRUE | Indicates whether the mapping is preferred for new uses. |
| created_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the mapping was created. |

### Classification rules

- GPC is a signal for commercial classification; NCM serves fiscal and customs purposes. Neither
  is Mercadô's navigation category.
- An unknown code may remain uncategorized until a reliable mapping exists.
- The model permits inactive mappings to remain as history.
- Use an active GPC mapping first. Use an active NCM mapping only when no GPC mapping exists.
- At most one active category mapping may exist for each taxonomy/code pair. If there is no active
  mapping, leave Product.category_id unset instead of inferring a category from text.

GPC and NCM are evidence for Mercadô's internal taxonomy, not replacements for it. A mapping does
not change the category of an already-recorded purchase line; history uses its category snapshot.

## Relationships to other domains

| Relationship | Interpretation |
| --- | --- |
| measurement_units → SKU | Optional unit describes fixed-package contents. |
| measurement_units → list/cart/history | The unit gives meaning to a recorded quantity. |
| measurement_units → price/comparison measure | The unit defines a price or comparison basis. |
| categories → Product | Category is optional and classifies the concept, not each individual price. |
| category_mappings → categories | An external code suggests an internal category; it does not change Category's role. |
| stores → price/session/purchase | Optional context; absence of a store is valid. |

### Example: classify first, compare only with evidence

Suppose a catalog item is categorized as `Food > Dairy`. That path helps a person browse products.
A comparison group such as “price per litre” answers a different question: whether two milk
presentations have measurements that support comparison on a common denominator. Belonging to the
same category does not prove that their contents can be compared.

If a package contains 750 g, the MASS units allow conversion to 0.75 kg. A 750 ml liquid package
can be converted within VOLUME. Turning either quantity into the other dimension requires a
reliable product-specific measure. A known store can be attached to a price, trip, or purchase;
leaving `store_id` absent is valid and does not mean “all stores.”

## What the database guarantees

| Guarantee | Effect |
| --- | --- |
| Unit code unique within a dimension | A dimension cannot have duplicate unit codes. The same short code may exist in another dimension if the domain permits it. |
| Positive conversion factor | A stored unit cannot use a zero or negative factor. |
| At most one base unit per dimension | A partial unique index prevents two units in one dimension from both being marked as base. It does not require every dimension to have a base unit. |
| Category slug and parent reference | Slugs are unique; a non-null parent must exist; a category cannot directly parent itself. |
| Active external-code mapping | At most one active mapping exists for a taxonomy/code pair. Inactive historical rows can remain. |
| Reference integrity | Products, units, prices, sessions, and purchases can refer only to existing reference rows where their foreign keys require it. |

Same-dimension conversion, prevention of longer category cycles, and product-specific equivalence
are application/domain responsibilities. Store identity remains intentionally opaque and carries
no inventory guarantee.

See also [Catalog and pricing](catalog-and-pricing.md), [Planning and active shopping](planning-and-shopping.md),
and [Purchase history](purchase-history.md).
