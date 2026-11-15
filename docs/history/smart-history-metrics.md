# Smart History metrics and UX alignment (US17 / UC021 and US22)

[Back to Purchase History domain](../database/domains/purchase-history.md) · [Back to Database overview](../database/mercado-database.md)

This document records the methodology and scope decisions for the **Smart History** screens (Figma screens **23 to 26**, tracked in `Backend-Mercado #34` and `#43`). It evaluates every statistic in the original Figma design against Mercadô's data model, reliability for new and light shoppers, user cognitive load, and the business/revenue model (`Frontend-Mercado #73`).

---

## 1. Design goal: streamline 4 analytical screens into 1 human-friendly view in the MVP

The initial Figma specification split purchase history across four tabs (`23 — Visão geral`, `24 — Recibos`, `25 — Categorias e preços`, `26 — Comparar compras`) with four KPI counters and multiple charts.

For general grocery shoppers — and especially for new or light users in the MVP — that layout creates three problems:

1. **Visual and cognitive overload**: too many numbers, percentages, and competing tabs before the shopper can even see their past purchases.
2. **Sparse or skewed early data**:
   - **Store names** on receipts have no data source (`stores` are out of scope).
   - **Category breakdowns** only cover catalog-linked lines (`sku_id != null`) and produce lines (`produceSlug`); manual lines fall into `Uncategorized`.
   - **Price variation lists (Screen 25)** require the exact same catalog SKU to be bought at least twice by the same user inside the period, leaving dedicated trend screens empty for new users until they accumulate multi-month history.
   - **Trip-to-trip comparison (Screen 26)** requires multiple comparable trips and historical volume; in the MVP, focus stays on **in-aisle unit-price comparison per kg or litre (US12)**, while multi-purchase comparison and deeper price-evolution views remain documented as **post-MVP features** aligned with the future subscription tier in the revenue model (`docs/revenue/modelo-de-receita.md` / `#73`).
3. **One unified MVP screen with an adaptive spending chart (`#43` & `Frontend-Mercado #90`)**:
   - Instead of a fixed 6-month UTC bar chart that leaves 4–5 bars at `0.00` for new shoppers, the spending chart returns to the MVP on the unified Smart History screen via `GET /api/purchases/spending-series`.
   - The server selects the chart granularity automatically from the selected range (`DAY` up to 14 days, `WEEK` Monday–Sunday for 15–120 days, `MONTH` over 120 days) in the application time zone (`America/Recife` by default), aligns `HistoryPeriod` to the same zone so the chart `totalSpent` matches `GET /api/purchases/summary` for the same range, marks partial boundary weeks/months with `partial: true`, and reports `enoughData: false` when fewer than 2 purchases exist in the range.

---

## 2. Evaluation matrix (Figma screens 23 to 26)

| Figma screen | Statistic / UI element | Data source | Implementable today | Reliability for new & light users | Value for shopper & business | Decision | Screen adaptation |
| --- | --- | --- | --- | --- | --- | --- | --- |
| **23–26 (Shared shell)** | Period filter (`7D`, `30D`, `3M`, `6M`, `1Y`, custom `from`/`to` dates) | `GET /api/purchases`, `/api/purchases/summary`, & `/api/purchases/spending-series` | **Yes** (PR #33 & `#43`) | **High** when paired with adaptive `DAY` / `WEEK` / `MONTH` chart buckets | **High** (lets shoppers inspect recent days, weeks, or months in one place) | **Keep** | Default to `30D` and let the shopper switch presets (`7D`, `30D`, `3M`, `6M`, `1Y`) or custom dates; all three endpoints share `HistoryPeriod` in the app time zone (`America/Recife`). |
| **23–26 (Shared shell)** | Period total spent (`totalSpent`) | `GET /api/purchases/summary` & `/api/purchases/spending-series` (`BigDecimal` sum of `purchase_lines.line_total_amount`) | **Yes** (PR #33 & `#43`) | **High** from the first completed purchase (`0.00` when empty) | **High** (primary answer to *"how much did I spend?"*) | **Keep** | Main headline figure at the top of the unified History screen; equals the sum of the chart buckets for the same range. |
| **23–26 (Shared shell)** | Change vs. previous period (`changeFromPreviousPeriod`) | `GET /api/purchases/summary` (`previousTotalSpent`, `differenceAmount`, `changePercent`, `direction`) | **Yes** (PR #33) | **Low** in the first period (`previousTotalSpent` is `0.00`, so `%` is `null`) | **Medium** once the shopper has >= 2 periods of history | **Adapt** | Render as one plain-language sentence (e.g., *"Você gastou R$ 45,30 a menos que nos 30 dias anteriores"*) **only** when `previousTotalSpent > 0`; hide when `0.00`. |
| **23–26 (Shared shell)** | Average per purchase (`averagePerPurchase`) | `GET /api/purchases/summary` (`totalSpent / purchaseCount`) | **Yes** (PR #33) | **Low** (a single small convenience trip distorts the average of a monthly grocery trip) | **Low** (confusing and unactionable for general shoppers) | **Omit in UI** | Keep in API response, omit from the History screen UI (use `averagePerBucket` on the spending chart instead). |
| **23–26 (Shared shell)** | Purchase count (`purchaseCount`) | `GET /api/purchases/summary` (`purchaseCount`) | **Yes** (PR #33) | **High** | **Medium** (contextualizes `totalSpent`) | **Adapt** | Show inline beneath the period total (e.g., *"em 3 compras nos últimos 30 dias"*) rather than as a separate KPI card. |
| **23–26 (Shared shell)** | Total items in period (`totalItems`) | `GET /api/purchases/summary` (`totalItems`, count of `purchase_lines`) | **Yes** (PR #33) | **Low** (sums lines across `PACKAGE`, `KG`, `L`, and `UNIT` without a common unit meaning) | **Low** | **Omit in UI** | Keep in API response, omit from the period summary UI; keep item count per individual receipt (`lineCount`). |
| **23–26 (Shared shell)** | 4-tab navigation (`Visão geral`, `Recibos`, `Categorias`, `Comparar`) | Client navigation state | **Yes** | **Low** (fragments sparse history across 4 tabs) | **Negative in MVP** (extra taps and visual noise) | **Simplify** | Collapse into **1 unified History screen** (Summary + Adaptive Spending Chart + Receipts list) with receipt detail on tap. |
| **23 — Visão geral** | Spending bar chart (`GET /api/purchases/spending-series`) | `GET /api/purchases/spending-series` (`granularity`: `DAY` <= 14d, `WEEK` 15–120d, `MONTH` > 120d; `averagePerBucket`, `enoughData`, `buckets[]`) | **Yes** (`#43`) | **High** (adapts to `DAY`, `WEEK`, or `MONTH`, flags `partial` boundary buckets, and signals `enoughData: false` when `< 2` purchases) | **High** (visualizes spending evolution over the selected range with totals matching the summary card) | **Keep in MVP (`#43` & `#90`)** | Render one bar chart of spending over time on the unified Smart History screen that adapts to the selected range (`7D`, `30D`, `3M`, `6M`, `1Y`, or custom `from`/`to`). |
| **23 — Visão geral** | Budget adherence insight (trips within ceiling) | `GET /api/purchases` (`items[].budgetResult`) | **Yes** (PR #33) | **High** whenever the shopper sets a trip budget | **High** (closes the feedback loop for US08 budget ceilings) | **Keep / Adapt** | Render as a short sentence (e.g., *"2 das 3 compras ficaram dentro do teto"*) when at least one purchase in the period had a budget; hide otherwise. |
| **23 — Visão geral** | Top spending category insight (`insights.topCategories`) | `GET /api/purchases/summary` (`insights.topCategories` from `category_*_snapshot`) | **Partial** (PR #33; SKU-linked and produce lines have categories) | **Medium** (accurate for catalog and produce items; manual items group under `Uncategorized`) | **Medium** for shopper awareness; must **never** drive ad targeting without explicit LGPD consent | **Adapt** | Show at most 1 plain-language sentence for the top *categorized* group (ignoring `Uncategorized`); hide if all items in the period are `Uncategorized`. |
| **23 — Visão geral** | Largest observed price increase (`insights.largestPriceIncrease`) | `GET /api/purchases/summary` (`insights.largestPriceIncrease` with `earlierObservedAt` and `laterObservedAt`) | **Partial** (PR #33; requires >= 2 purchases of the same item in the period) | **Low** for new users (`null` until a repeat purchase occurs); **High** for returning users | **High** (directly reinforces price awareness and future subscription value) | **Adapt** | Render 1 sentence with explicit observation dates (e.g., *"Café Pilão 500g subiu de R$ 15,00 (12/out) para R$ 16,90 (26/out)"*) when present; hide when `null`. |
| **24 — Recibos** | Store / supermarket name on receipt cards | `purchases.store_id` (nullable; no store capture flow exists) | **No** (stores are out of scope) | **None** | **None** | **Omit** | Title each receipt by its completion date (e.g., *"18 de out."*) and item count; never display a store name. |
| **24 — Recibos** | Receipt card summary (`completedAt`, `totalAmount`, `lineCount`) | `GET /api/purchases` | **Yes** (PR #33) | **High** from the first completed purchase | **High** (core digital receipt ledger) | **Keep** | List directly on the unified History screen below the chart and summary sentences. |
| **24 — Recibos** | Receipt budget result pill (`budgetResult`) | `GET /api/purchases` & `/api/purchases/{id}` (`WITHIN_BUDGET` / `OVER_BUDGET`, `amount`) | **Yes** (PR #33) | **High** whenever a trip budget was set | **High** (immediate per-trip budget feedback) | **Keep** | Show a single semantic badge on the receipt row (`Dentro do teto` / `Passou R$ X`); omit badge when `budgetResult == null`. |
| **24 — Recibos** | Per-receipt category composition bar on receipt list cards (`categoryComposition`) | `GET /api/purchases` (`items[].categoryComposition`) | **Partial** (PR #33) | **Low–Medium** (visual clutter on every row; manual lines show as `Uncategorized`) | **Low** on collapsed list rows | **Omit on list card** | Keep receipt list rows clean (date, total, items, budget badge only). |
| **24 — Recibos** | Receipt detail (`lines`, `checklist`, `budgetResult`) | `GET /api/purchases/{purchaseId}` | **Yes** (PR #33) | **High** | **Very High** (immutable record of what was bought and planned) | **Keep** | Open in a bottom sheet or detail screen when the shopper taps a receipt card. |
| **25 — Categorias e preços** | Dedicated Category Spending & Price Variation screen/tab | Category snapshots and repeat SKU observations across `purchase_lines` | **Partial** (summary insights in PR #33; full endpoint in `#28`) | **Very Low** for new/light users (empty until repeat SKU purchases happen across multiple trips) | **High long-term** (strong candidate for the future paid subscription tier in `#73` once users accumulate multi-month history) | **Defer outside MVP (Post-MVP)** | In the MVP, surface `insights.largestPriceIncrease` and `insights.topCategories` from PR #33 on the main History view; defer the dedicated price-evolution screen (`#28` / `#51`) to post-MVP. |
| **26 — Comparar compras** | Purchase A vs. Purchase B comparison screen/tab | Two purchases and their `purchase_lines` | **No** (`Backend #28` + `Frontend #51`) | **Low** in early usage (requires multiple comparable trips of similar profile) | **Medium–High post-MVP** (valuable analytical feature in the future subscription tier of the revenue model `#73`) | **Defer outside MVP (Post-MVP)** | Defer Screen 26 (`#28` / `#51`) to post-MVP, keeping it documented in the revenue model roadmap for future paid plans. |

---

## 3. Target MVP screen structure and empty states

### Unified History screen (`Histórico`)
1. **Period selector (`7D`, `30D`, `3M`, `6M`, `1Y`, or custom `from`/`to` dates)**:
   - Defaults to `30D` and drives `GET /api/purchases/summary`, `GET /api/purchases/spending-series`, and `GET /api/purchases` in the application time zone (`America/Recife` by default).
2. **Period total card**:
   - Displays `totalSpent` in BRL and `purchaseCount` inline (e.g., `R$ 832,40 · em 3 compras nos últimos 30 dias`).
3. **Adaptive spending-over-time bar chart (`GET /api/purchases/spending-series`)**:
   - Granularity is selected automatically by the server:
     - `<= 14` days: `DAY` (one bar per day).
     - `15..120` days: `WEEK` (Monday to Sunday).
     - `> 120` days: `MONTH` (one bar per calendar month).
   - Every bucket in the range is returned (`totalSpent: "0.00"` and `purchaseCount: 0` when empty), first/last buckets that cover only part of a week or month are marked `partial: true`, and bucket totals sum to `totalSpent` (matching `GET /api/purchases/summary`).
   - When `enoughData == false` (`< 2` purchases in the selected range), the series is still returned so the UI can show a friendly sparse-data note alongside or in place of the bars.
4. **Plain-language highlights (0 to 3 sentences, rendered conditionally)**:
   - **Budget**: shown only if >= 1 purchase in the period has `budgetResult != null`.
   - **Spending change vs. previous period**: shown only if `changeFromPreviousPeriod.previousTotalSpent > 0`.
   - **Price increase or top category**: shows `insights.largestPriceIncrease` (with both observation dates) when non-null, or the top non-`Uncategorized` entry from `insights.topCategories`.
   - *New/light user adaptation*: if a user has only 1 purchase with no budget and only manual items, this block gracefully collapses rather than rendering empty boxes or `"N/A"` placeholders.
5. **Receipts list (`Suas compras`)**:
   - Each row displays: formatted date (`completedAt`), `totalAmount`, `lineCount` (`"23 itens"`), and an optional `budgetResult` pill (`"Dentro do teto"` or `"Passou R$ 4,00"`).
   - Tapping a row opens the **Receipt Detail** sheet (`GET /api/purchases/{purchaseId}`) with the item lines (`name`, `quantity`, `unit`, `priceAmount`, `lineTotal`), `budgetResult`, and `checklist` snapshot.
6. **Empty state (0 purchases)**:
   - When `purchaseCount == 0` and the receipts list is empty, show a single friendly empty state inviting the shopper to complete their first shopping trip — no zeroed charts or empty tables.

---

## 4. Alignment with the revenue model (`Frontend-Mercado #73` — Mercadô Ads & future subscription)

From the revenue model analysis (`docs/revenue/modelo-de-receita.md` in `Frontend-Mercado`):

- **Trust boundary**: paid placements must never alter rankings, unit-price comparisons, substitutions, or historical receipt facts.
- **Privacy (LGPD)**: purchase history can reveal sensitive household habits (health, diet, income). Historical categories and purchased items must **not** be used to target personalized ads without explicit, separate opt-in consent and a privacy policy.
- **Post-MVP Subscription Value (`#28` and `#51`)**: while the MVP focuses on a fast, single-screen utility supported by non-intrusive ads (`AdSlot` on discovery/post-checkout surfaces), **multi-month price evolution per item (Screen 25)** and **purchase-to-purchase comparison (Screen 26)** remain documented in the product and revenue roadmap as **post-MVP features** that justify a future paid subscription plan once shoppers accumulate historical depth.

---

## 5. Scope alignment across issues

| Issue | Scope | Agreed action |
| --- | --- | --- |
| **`Backend-Mercado PR #33` (`#27`)** | `GET /api/purchases` (period filter + receipt `budgetResult` and `categoryComposition`), `GET /api/purchases/{id}`, and `GET /api/purchases/summary` | **Merged.** Provides the receipt ledger, period summary, and rule-based insights. |
| **`Backend-Mercado #43`** | `GET /api/purchases/spending-series` with adaptive `DAY` / `WEEK` / `MONTH` buckets in the app time zone (`America/Recife`), `partial` boundary flags, `enoughData`, and demo seed script | **In MVP.** Powers the adaptive spending bar chart on the unified Smart History screen and unblocks `Frontend-Mercado #90`. |
| **`Backend-Mercado #28`** | Dedicated category spending, multi-item price trends, and purchase-to-purchase comparison endpoints | **Closed as outside the MVP (Fora do MVP / Pós-MVP).** Preserved in the roadmap and revenue model (`#73`) for future subscription tiers once users build multi-month purchase history. |
| **`Frontend-Mercado #50` & `#90`** | Unified Smart History screen (`#50`, merged in PR `#89`) + adaptive spending bar chart (`#90`) | **In MVP.** Single-screen Smart History view with period filter, summary card, adaptive spending chart (`#90`), conditional plain-language highlights, receipts list, and receipt detail sheet. |
| **`Frontend-Mercado #51`** | Screen 25 (categories & price trends tab) + Screen 26 (compare two purchases tab) | **Closed as outside the MVP (Fora do MVP / Pós-MVP).** Deferred alongside `Backend #28` as post-MVP functionality aligned with the revenue model (`#73`). |
