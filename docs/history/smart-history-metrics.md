# Smart History metrics and UX alignment (US17 / UC021 and US22)

[Back to Purchase History domain](../database/domains/purchase-history.md) · [Back to Database overview](../database/mercado-database.md)

This document records the methodology and scope decisions for the **Smart History** screens (Figma screens **23 to 26**, tracked in `Backend-Mercado #34`). It evaluates every statistic in the original Figma design against Mercadô's data model, reliability for new and light shoppers, user cognitive load, and the business/revenue model (`Frontend-Mercado #73`).

---

## 1. Design goal: streamline 4 analytical screens into 1 human-friendly view

The initial Figma specification split purchase history across four tabs (`23 — Visão geral`, `24 — Recibos`, `25 — Categorias e preços`, `26 — Comparar compras`) with a dense header of five period chips (`7D`, `30D`, `3M`, `6M`, `1Y`) and four KPI counters.

For general grocery shoppers — and especially for new or light users — that layout creates three problems:

1. **Visual and cognitive overload**: too many numbers, percentages, and charts before the shopper can even see their past purchases.
2. **Sparse or skewed early data**:
   - **Store names** on receipts have no data source (`stores` are out of scope).
   - **Category breakdowns** only cover catalog-linked lines (`sku_id != null`); manual lines fall into `Uncategorized`.
   - **Price variation lists** require the exact same catalog SKU to be bought at least twice by the same user inside the period, leaving dedicated trend screens empty for new users.
   - **Trip-to-trip comparison (Screen 26)** compares trips of different sizes (for example, a monthly stock-up vs. a quick bakery run) and competes with Mercadô's core value proposition: **in-aisle unit-price comparison per kg or litre (US12)**.
3. **Zero extra backend work needed**: `Backend-Mercado PR #33` (`GET /api/purchases`, `GET /api/purchases/{purchaseId}`, and `GET /api/purchases/summary`) already delivers every metric that passes the reliability and simplicity bar.

---

## 2. Evaluation matrix (Figma screens 23 to 26)

| Figma screen | Statistic / UI element | Data source | Implementable today | Reliability for new & light users | Value for shopper & business | Decision | Screen adaptation |
| --- | --- | --- | --- | --- | --- | --- | --- |
| **23–26 (Shared shell)** | Period filter chips (`7D`, `30D`, `3M`, `6M`, `1Y`, custom dates) | `GET /api/purchases` & `/api/purchases/summary` (`period`, `from`, `to`) | **Yes** (PR #33) | **Low** (for new users, `30D`, `3M`, `6M`, and `1Y` show the exact same purchases) | **Low** in UI (clutters top of screen); **Medium** in API for future long-history views | **Adapt** | Keep query parameters in backend PR #33, but remove the 5-chip filter bar from the mobile UI and default to the **last 30 days**. |
| **23–26 (Shared shell)** | Period total spent (`totalSpent`) | `GET /api/purchases/summary` (`totalSpent`, `BigDecimal` sum of `purchase_lines.line_total_amount`) | **Yes** (PR #33) | **High** from the first completed purchase (`0.00` when empty) | **High** (primary answer to *"how much did I spend?"*) | **Keep** | Main headline figure at the top of the unified History screen. |
| **23–26 (Shared shell)** | Change vs. previous period (`changeFromPreviousPeriod`) | `GET /api/purchases/summary` (`previousTotalSpent`, `differenceAmount`, `changePercent`, `direction`) | **Yes** (PR #33) | **Low** in the first month (`previousTotalSpent` is `0.00`, so `%` is `null`) | **Medium** once the shopper has >= 2 periods of history | **Adapt** | Render as one plain-language sentence (e.g., *"Você gastou R$ 45,30 a menos que nos 30 dias anteriores"*) **only** when `previousTotalSpent > 0`; hide when `0.00`. |
| **23–26 (Shared shell)** | Average per purchase (`averagePerPurchase`) | `GET /api/purchases/summary` (`totalSpent / purchaseCount`) | **Yes** (PR #33) | **Low** (a single small convenience trip distorts the average of a monthly grocery trip) | **Low** (confusing and unactionable for general shoppers) | **Drop (UI)** | Omit from the History screen UI. |
| **23–26 (Shared shell)** | Purchase count (`purchaseCount`) | `GET /api/purchases/summary` (`purchaseCount`) | **Yes** (PR #33) | **High** | **Medium** (contextualizes `totalSpent`) | **Adapt** | Show inline beneath the period total (e.g., *"em 3 compras nos últimos 30 dias"*) rather than as a separate KPI card. |
| **23–26 (Shared shell)** | Total items in period (`totalItems`) | `GET /api/purchases/summary` (`totalItems`, count of `purchase_lines`) | **Yes** (PR #33) | **Low** (sums lines across `PACKAGE`, `KG`, `L`, and `UNIT` without a common unit meaning) | **Low** | **Drop (UI)** | Omit from the period summary; keep item count only per individual receipt (`lineCount`). |
| **23–26 (Shared shell)** | 4-tab navigation (`Visão geral`, `Recibos`, `Categorias`, `Comparar`) | Client navigation state | **Yes** | **Low** (fragments sparse history across 4 tabs) | **Negative** (extra taps and visual noise) | **Drop** | Collapse into **1 unified History screen** (Summary + Receipts list) with receipt detail on tap. |
| **23 — Visão geral** | 6-month spending bar chart (`monthlySeries`) | `GET /api/purchases/summary` (`monthlySeries`, 6 UTC calendar months) | **Yes** (PR #33) | **Low** in months 1–2 (4 or 5 of the 6 bars are `0.00`) | **Low** (charts require interpretation; a sentence is faster to read) | **Drop (History UI)** | Remove the bar chart from the History screen; communicate evolution via short summary sentences. |
| **23 — Visão geral** | Budget adherence insight (trips within ceiling) | `GET /api/purchases` (`items[].budgetResult`) | **Yes** (PR #33) | **High** whenever the shopper sets a trip budget | **High** (closes the feedback loop for US08 budget ceilings) | **Keep / Adapt** | Render as a short sentence (e.g., *"2 das 3 compras ficaram dentro do teto"*) when at least one purchase in the period had a budget; hide otherwise. |
| **23 — Visão geral** | Top spending category insight (`insights.topCategories`) | `GET /api/purchases/summary` (`insights.topCategories` from `category_*_snapshot`) | **Partial** (PR #33; only SKU-linked lines have categories) | **Medium** (accurate for scanned catalog items; manual items group under `Uncategorized`) | **Medium** for shopper awareness; must **never** drive ad targeting without explicit LGPD consent | **Adapt** | Show at most 1 plain-language sentence for the top *categorized* group (ignoring `Uncategorized`); hide if all items in the period are `Uncategorized`. |
| **23 — Visão geral** | Largest observed price increase (`insights.largestPriceIncrease`) | `GET /api/purchases/summary` (`insights.largestPriceIncrease` with `earlierObservedAt` and `laterObservedAt`) | **Partial** (PR #33; requires >= 2 purchases of the same item in the period) | **Low** for new users (`null` until a repeat purchase occurs); **High** for returning users | **High** (directly reinforces price awareness and future subscription value) | **Adapt** | Render 1 sentence with explicit observation dates (e.g., *"Café Pilão 500g subiu de R$ 15,00 (12/out) para R$ 16,90 (26/out)"*) when present; hide when `null`. |
| **24 — Recibos** | Store / supermarket name on receipt cards | `purchases.store_id` (nullable; no store capture flow exists) | **No** (stores are out of scope) | **None** | **None** | **Drop** | Title each receipt by its completion date (e.g., *"18 out"*) and item count; never display a store name. |
| **24 — Recibos** | Receipt card summary (`completedAt`, `totalAmount`, `lineCount`) | `GET /api/purchases` | **Yes** (PR #33) | **High** from the first completed purchase | **High** (core digital receipt ledger) | **Keep** | List directly on the unified History screen below the summary sentences. |
| **24 — Recibos** | Receipt budget result pill (`budgetResult`) | `GET /api/purchases` & `/api/purchases/{id}` (`WITHIN_BUDGET` / `OVER_BUDGET`, `amount`) | **Yes** (PR #33) | **High** whenever a trip budget was set | **High** (immediate per-trip budget feedback) | **Keep** | Show a single semantic badge on the receipt row (`No teto` / `Passou R$ X`); omit badge when `budgetResult == null`. |
| **24 — Recibos** | Per-receipt category composition bar on receipt list cards (`categoryComposition`) | `GET /api/purchases` (`items[].categoryComposition`) | **Partial** (PR #33) | **Low–Medium** (visual clutter on every row; manual lines show as `Uncategorized`) | **Low** on collapsed list rows | **Drop from list card** | Keep receipt list rows clean (date, total, items, budget badge only). |
| **24 — Recibos** | Receipt detail (`lines`, `checklist`, `budgetResult`) | `GET /api/purchases/{purchaseId}` | **Yes** (PR #33) | **High** | **Very High** (immutable record of what was bought and planned) | **Keep** | Open in a bottom sheet or detail screen when the shopper taps a receipt card. |
| **25 — Categorias e preços** | Dedicated Category Spending screen/tab | Category snapshots on `purchase_lines` | **Partial** | **Low–Medium** (`Uncategorized` share can dominate when manual entry is used) | **Low** as a separate screen (redundant with the top-category sentence) | **Drop (screen)** | Do not build a separate tab or endpoint; rely on `insights.topCategories` from `GET /api/purchases/summary` (PR #33). |
| **25 — Categorias e preços** | Dedicated Price Variation / Trends list screen/tab | Repeat SKU observations across `purchase_lines` | **Partial** | **Very Low** for new/light users (screen is empty until repeat SKU purchases happen) | **Medium** long-term (candidate for a future paid tier once users accumulate multi-month history) | **Drop (screen in MVP)** | Do not build a separate screen/endpoint in the MVP; surface `insights.largestPriceIncrease` from PR #33 on the main History view. |
| **26 — Comparar compras** | Purchase A vs. Purchase B comparison screen/tab | Two purchases and their `purchase_lines` | **No** (would require `Backend #28` + `Frontend #51`) | **Low** (real shopping trips vary widely in size and purpose, making trip-vs-trip category deltas noisy) | **Very Low** (confuses users and dilutes focus on the in-aisle Unit-Price Comparator, US12) | **Drop** | Remove Screen 26 from scope completely. |

---

## 3. Target screen structure and empty states

### Unified History screen (`Histórico`)
1. **Period total card (Last 30 days)**:
   - Displays `totalSpent` in BRL and `purchaseCount` inline (e.g., `R$ 832,40 · em 3 compras nos últimos 30 dias`).
2. **Plain-language highlights (0 to 3 sentences, rendered conditionally)**:
   - **Budget**: shown only if >= 1 purchase in the period has `budgetResult != null`.
   - **Spending change vs. previous 30 days**: shown only if `changeFromPreviousPeriod.previousTotalSpent > 0`.
   - **Price increase or top category**: shows `insights.largestPriceIncrease` (with both observation dates) when non-null, or the top non-`Uncategorized` entry from `insights.topCategories`.
   - *New/light user adaptation*: if a user has only 1 purchase with no budget and only manual items, this block gracefully collapses rather than rendering empty boxes or `"N/A"` placeholders.
3. **Receipts list (`Suas compras`)**:
   - Each row displays: formatted date (`completedAt`), `totalAmount`, `lineCount` (`"23 itens"`), and an optional `budgetResult` pill (`"No teto"` or `"Passou R$ 4,00"`).
   - Tapping a row opens the **Receipt Detail** sheet/screen (`GET /api/purchases/{purchaseId}`) with the item lines (`name`, `quantity`, `unit`, `priceAmount`, `lineTotal`), `budgetResult`, and `checklist` snapshot.
4. **Empty state (0 purchases)**:
   - When `purchaseCount == 0` and the receipts list is empty, show a single friendly empty state inviting the shopper to complete their first shopping trip — no zeroed charts or empty tables.

---

## 4. Alignment with the revenue model (`Frontend-Mercado #73` — Mercadô Ads)

From the revenue model analysis (`docs/revenue/modelo-de-receita.md` in `Frontend-Mercado`):

- **Trust boundary**: paid placements must never alter rankings, unit-price comparisons, substitutions, or historical receipt facts.
- **Privacy (LGPD)**: purchase history can reveal sensitive household habits (health, diet, income). Historical categories and purchased items must **not** be used to target personalized ads without explicit, separate opt-in consent and a privacy policy.
- **Discovery vs. decision surfaces**: if ad network banners (AdMob) are introduced on discovery surfaces (such as Home or the post-checkout completion screen), keeping Smart History as a fast, single-screen utility avoids trapping users in empty analytical tabs. Advanced multi-month price-trend tracking remains a natural candidate for a future subscription tier once users have accumulated enough history to justify it.

---

## 5. Rescoping of dependent issues

| Issue | Previous scope | Agreed action |
| --- | --- | --- |
| **`Backend-Mercado PR #33` (`#27`)** | `GET /api/purchases` (period filter + receipt `budgetResult` and `categoryComposition`), `GET /api/purchases/{id}`, and `GET /api/purchases/summary` | **Keep and merge as-is.** PR #33 already provides 100% of the backend data required by the streamlined History view. |
| **`Backend-Mercado #28`** | Dedicated category spending, multi-item price trends, and purchase-to-purchase comparison endpoints | **Close as not planned (dropped).** Standalone category/trend/trip-comparison endpoints are no longer needed for the MVP. |
| **`Frontend-Mercado #50`** | Smart History shell + Screen 23 (6-month chart + insights) + Screen 24 (receipts) | **Rescope (simplify).** Build a single unified History screen: 30-day total card, up to 3 conditional plain-language highlight sentences, clean receipts list (without store names or per-card category bars), and receipt detail sheet/view. |
| **`Frontend-Mercado #51`** | Screen 25 (categories & price trends tab) + Screen 26 (compare two purchases tab) | **Close as not planned (dropped).** Screens 25 and 26 are removed as standalone tabs; their high-signal takeaways are already covered by the conditional highlight sentences in `#50`. |
