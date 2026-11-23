# Mercadô Backend

Mercadô REST backend, prepared to support the grocery-shopping domain.

The repository includes the JWT authentication API, the shopping API (budgeted shopping sessions, cart, substitutions, purchase completion, and history), barcode lookup through a replaceable external catalog adapter, and a persistent model for users, catalog, prices, shopping lists, and purchases.

## What’s included

- Spring Boot REST API with request validation and RFC 9457 Problem Details.
- PostgreSQL with a five-step Flyway baseline for the Mercadô data model.
- JWT access-token authentication and BCrypt password hashing.
- Shopping API with server-side totals, unit conversion, idempotent purchase completion, and
  client-generated IDs that make session start and line creation safe to retry offline.
- Barcode lookup and catalog search, with an Open Facts adapter behind a catalog port.
- Shelf-label and produce-sign reading from on-device OCR text, with deterministic rules and an optional language model (Gemini) behind a validated port.
- Scalar API reference backed by an OpenAPI specification.
- Spring Boot Actuator health checks and Prometheus metrics.
- Docker Compose for local API and database development.
- A Dev Container that prepares the development environment and downloads dependencies.
- Gradle Wrapper, a version catalog, Lombok, and Spotless formatting.
- Unit, adapter, architecture, and HTTP flow tests; flow tests use a real PostgreSQL database through Testcontainers.
- GitHub Actions CI and Renovate dependency update proposals.

The data model is documented in [the Mercadô database overview](docs/database/mercado-database.md), with one detailed page for each domain.

## Requirements

For the container-based workflow:

- Git
- Docker with Docker Compose v2

For the Dev Container workflow:

- VS Code
- The Dev Containers extension
- Docker available to VS Code

For running Gradle directly on your machine, JDK 25 is required. The included Gradle Wrapper downloads and runs the configured Gradle distribution.

On Windows, run the shell commands below from WSL, Git Bash, or the Dev Container terminal.

## Quick start

From the project directory, start the API and database:

```bash
./api all up
```

The helper creates `.env` from `.env.example` if it does not exist. Review `.env` and use local-only credentials for development. If `.env` already exists, the helper preserves it; add or update `DB_ADMIN_USER`, `DB_ADMIN_PASSWORD`, `DB_PORT`, and `API_PORT` as needed. If either host port is occupied, the helper retries with the next port and prints the selected ports after startup.

By default, the API is available at:

- API base URL: `http://localhost:18080` (the helper prints the selected port)
- Scalar API reference: `http://localhost:18080/docs`
- OpenAPI document: `http://localhost:18080/api`
- Domain model guide: `http://localhost:18080/docs/domain-model.html`
- PostgreSQL from the host: `localhost:15432` by default (the helper prints the selected port)

The Compose setup waits for PostgreSQL to become healthy before starting the API. Flyway applies pending migrations when the application starts.

### API helper commands

```bash
./api db up             # Start only the database
./api db reset          # Delete local database data after confirmation, then start a fresh database
./api all up            # Build and start the API and database
./api all down          # Stop the services and keep the database volume
./api rebuild all       # Rebuild the API image and pull the database image
./api rebuild api up    # Rebuild one service (api or database), then start it
./api help              # Show available commands
```

The PostgreSQL cluster uses its own `postgres_data` volume. `./api db reset` stops the local Compose services, asks you to type `RESET`, deletes only this project's PostgreSQL volume, and starts a fresh database. This permanently removes all local database data, including users and development records. The API stays stopped; run `./api all up` to start it and apply Flyway migrations. `./api db up` and `./api all down` preserve the database volume. Existing data is not copied automatically when changing database engines; export and import it separately if it must be preserved.

## Dev Container

Open this repository in VS Code and select **Dev Containers: Reopen in Container**.

The Dev Container uses the existing checkout as its workspace, prepares a local `.env` file, and downloads the project dependencies. Gradle uses a persistent cache volume. The post-create setup starts the database; start the API and database together when you are ready to run the application:

```bash
./api all up
```

The container includes Docker tooling for running the project’s Compose services. Git operations use the mounted checkout and the credentials forwarded by the Dev Containers setup on the host.

## Example API

### Authentication

- `POST /api/authentication/register` starts a sign-up with `fullName`, `email`, `password`, and `acceptedTermsVersion` (the version of the terms of use and privacy policy the user accepted, stored as received) and emails a six-digit code (`202`, no tokens yet). Without the acceptance it answers `400`.
- `POST /api/authentication/register/verify` confirms the code, creates the user with the accepted terms version and the confirmation time, and starts a device session (`201` with tokens).
- `POST /api/authentication/register/resend` sends a new code; it is rate limited and does not reveal whether the email has a pending sign-up.
- `POST /api/authentication/login` starts a new device session.
- `POST /api/authentication/refresh` rotates the refresh token and returns a new access and refresh token.
- `POST /api/authentication/logout` revokes the device session identified by a refresh token in the request body.
- `POST /api/authentication/logout-all` revokes every session for the authenticated user.
- `POST /api/authentication/forgot-password` emails a six-digit reset code (valid for 10 minutes) if the account exists. It always returns `200`; calling it again sends a new code, at most once every 30 seconds and five times per hour.
- `POST /api/authentication/verify-reset-code` checks the code without consuming it (`204`), so the app can ask for the new password.
- `POST /api/authentication/reset-password` takes `email`, `code`, and `newPassword`, replaces the password, consumes the code, and revokes active sessions (`204`). A wrong, expired, or unknown code returns `400 INVALID_RESET_CODE`; five wrong attempts invalidate the code.
- `GET /api/users/me` returns the authenticated user's name, email, and default budget; `PATCH /api/users/me` updates the name or the default budget (`null` clears it).

Sign-up and password-reset codes are sent by email. Set `MAIL_PROVIDER=brevo` with `BREVO_API_KEY` and `BREVO_SENDER_EMAIL` in any environment where people register; with the default `MAIL_PROVIDER=none`, codes are only written to the application log, which is meant for local development only: anyone who can read the log can reset any password.

This API uses one HTTP JSON contract for native and web clients. Login and registration return
both tokens in the response body; no user ID is returned separately because the user ID is in
the access JWT `sub` claim.

```json
{
  "accessToken": "<short-lived-jwt>",
  "refreshToken": "<opaque-refresh-token>"
}
```

Send the access token as `Authorization: Bearer <accessToken>` to protected endpoints. Access
tokens last 15 minutes by default. Shortly before the JWT `exp` time, send the current refresh
token to `/api/authentication/refresh`:

```json
{
  "refreshToken": "<current-refresh-token>"
}
```

The refresh response contains a new access token and a rotated refresh token. Replace both stored
values together and serialize refresh calls so concurrent requests do not submit the same token.
If an API call returns `401` because the access token expired, the client may refresh once and
retry that request. If refresh returns `401` with `code: INVALID_REFRESH_TOKEN`, clear local
credentials and ask the user to sign in again. To log out one device, send its current refresh
token in the same JSON shape to `/api/authentication/logout`; `logout-all` requires a bearer
access token.

Native clients should store refresh tokens in platform-protected storage, such as Apple Keychain
or Android Keystore. Browser clients receive tokens in JavaScript-readable JSON: keep access
tokens in memory where practical, carefully assess whether and where refresh tokens are persisted,
and protect the web application against XSS. Never include tokens in logs, analytics, or error
reports. Use HTTPS outside local development. Browser applications on another origin must set
`CORS_ALLOWED_ORIGINS` to the exact trusted origin or origins. This API does not use cookie-based
authentication or credentialed CORS.

Each login creates an independent session for that device. Sessions do not expire from inactivity,
but have a 90-day absolute lifetime from login; rotating the refresh token does not extend it. At
that limit, the user must log in again. Logging out revokes refresh capability immediately, while
already issued access tokens can remain valid for up to 15 minutes. Use `logout-all` when the user
wants to revoke all devices.

Refresh tokens are random opaque values. The database stores only their SHA-256 hashes. Each
successful refresh invalidates the submitted token and issues a replacement. Reuse of a rotated
token revokes that device session, which helps contain a stolen token.

### Shopping

All shopping endpoints require a bearer access token. Money and quantities are sent as decimal
strings (`"13.90"`, `"1.2"`); requests also accept JSON numbers. Units are identified by code
(`G`, `KG`, `ML`, `L`, `UNIT`, `PACKAGE`, ...). A price applies to one `priceUnit`, which defaults
to the line's `unit`. The server calculates every total.

A catalog SKU (Stock Keeping Unit) identifies one specific product presentation that a shopper
can select, such as a particular size or selling mode. The `skuId` field points to that catalog
record; catalog lookup returns it as `sku.id`, which the client sends as `skuId` when adding that
choice to the cart. A manual cart item may have no SKU.

**GTIN** (Global Trade Item Number) is a standardized trade-item identifier commonly encoded in a
retail barcode. This API accepts 8, 12, 13, or 14 digits with a valid check digit and rejects
restricted store-internal or variable-weight codes. The identifier helps resolve a catalog
presentation; it does not contain the product description or price. Leading zeroes are preserved.

| Method | Path | Purpose |
| --- | --- | --- |
| GET | `/api/measurement-units` | Units available for quantities and prices |
| POST | `/api/shopping-sessions` | Start a trip with an optional `budgetAmount`; an optional client `id` makes a retry return the same session (200) |
| GET | `/api/shopping-sessions/active` | The trip in progress, or 404 `NO_ACTIVE_SHOPPING_SESSION` |
| GET, PATCH | `/api/shopping-sessions/{id}` | Read the trip; change or remove (`null`) the budget |
| POST | `/api/shopping-sessions/{id}/cancel` | End the trip without a purchase |
| POST | `/api/shopping-sessions/{id}/cart-items` | Add a manual, catalog (`skuId`), or scanned (`barcode` with a GTIN) item; an optional client `id` makes a retry return the session (200) without a second line |
| PATCH, DELETE | `/api/shopping-sessions/{id}/cart-items/{itemId}` | Edit or remove a line; DELETE is idempotent |
| POST | `/api/shopping-sessions/{id}/cart-items/{itemId}/substitutions` | Replace a line with another option |
| POST | `/api/shopping-sessions/{id}/substitutions/{substitutionId}/revert` | Undo the latest replacement |
| POST | `/api/shopping-sessions/{id}/complete` | Record the purchase; repeating returns the same purchase |
| GET | `/api/purchases`, `/api/purchases/{id}` | Digital receipts with optional period/date filters (`7D`, `30D`, `3M`, `6M`, `1Y`, or `from`/`to`), budget result, and category composition |
| GET | `/api/purchases/summary` | Smart History period summary, previous-period change, 6-month series, and rule-based insights |
| GET | `/api/purchases/spending-series` | Adaptive spending-over-time series (`DAY`, `WEEK`, or `MONTH` buckets in `APP_TIME_ZONE`, default `America/Recife`) for the Smart History chart |
| GET | `/api/me/item-history?q=&sort=recent\|frequent` | Items bought before with their last price |
| GET | `/api/catalog/lookup?barcode=` | Product identity by barcode/GTIN; never a price |
| GET | `/api/catalog/skus?q=` | Local catalog search by name, brand, or barcode prefix |
| GET, POST | `/api/comparisons` | Compare N products on a normalized unit-price basis (read-only) |
| GET | `/api/comparison-groups` | Active comparison groups (`KG`, `L`, ...) |
| GET, POST | `/api/price-observations` | List or record private price observations for catalog SKUs |
| POST | `/api/price-observations/batch` | Record up to 20 private price observations at once, all or none |
| POST | `/api/capture/label-readings` | Read a shelf label or produce sign from OCR lines; stores nothing |
| GET | `/api/capture/produce` | Produce reference list: species, varieties, synonyms, category, unit |
| GET | `/api/capture/models/produce` | The on-device produce recognition model: version, SHA-256, labels, input, thresholds |
| GET | `/api/capture/models/produce/{version}/download` | A short-lived, credential-free link to the model file |

Every session change returns the whole session with a `summary` (`totalAmount`,
`remainingAmount`, `budgetUsedPercent`, `overBudget`). The budget is informational: it never
blocks a change, and the remaining amount may be negative. Starting from a shopping list is not
available yet and returns 400 `SHOPPING_LISTS_NOT_SUPPORTED`.

Each cart line records how it was filled in: `entryMethod` (`MANUAL`, `BARCODE`, `CATALOG_SEARCH`,
`HISTORY`, `SHELF_LABEL`, `PRODUCE_SIGN`, `PRODUCE_LIST`, `PRODUCE_CAMERA`) for its identity and `priceSource` (`MANUAL`,
`SHELF_LABEL`, `PRODUCE_SIGN`) for its price. Both default to `MANUAL`; `entryMethod` never changes,
and a `PATCH` that changes the price without `priceSource` records a correction (`MANUAL`).
Completing a trip records a catalog line's price read from a shelf label as an `OCR_CONFIRMED`
observation.

### Notifications

- `POST /api/me/push-devices` registers or refreshes the FCM token of the user's Android device (`token`, `platform=ANDROID`) and answers `204`. A token already registered by another account moves to the caller.
- `DELETE /api/me/push-devices/{token}` removes the token (`204`). A token that is unknown or belongs to another user answers `404`.
- `POST /api/authentication/logout-all` and a password reset also remove all of the user's tokens.
- An active shopping session with no changes for `PUSH_IDLE_REMINDER_HOURS` (default 3) triggers one reminder, at most once per session and never for completed or cancelled ones. The notification carries `type=shopping_session_idle` and a `url` that defaults to `/basket`, the app's cart route; `PUSH_REMINDER_URL_TEMPLATE` overrides it, with `{sessionId}` replaced by the session id.

Push notifications use Firebase Cloud Messaging and only Android is supported. Set `PUSH_PROVIDER=firebase` and `FIREBASE_CREDENTIALS_JSON` (the service account JSON, or its base64 on a single line) in the environments where devices should be notified. With the default `PUSH_PROVIDER=none` nothing is sent and no credentials are needed, which is the right setting for local runs and CI. Tokens that FCM rejects for good (unregistered, registered to another sender, or malformed) are deleted. Never commit the credentials.

### External product catalog

Barcode lookups read the local catalog first, then an external catalog through a replaceable
adapter selected by `CATALOG_PROVIDER`:

- `none` (default): local catalog only.
- `open-facts`: Open Food Facts, Open Products Facts, Open Beauty Facts, and Open Pet Food Facts,
  asked at once and preferred in that order, within `OPEN_FACTS_TIMEOUT` (2 s) for all of them; a
  database that has not answered by then counts as failed and is retried after an hour. Set
  `OPEN_FACTS_USER_AGENT` to `AppName/Version (project contact email)`.

Answers are stored as provisional catalog products, and unknown codes are cached for seven days.
An external catalog failure returns `found: false`, so the app continues with manual entry. Open
Facts data is licensed under ODbL (images under CC BY-SA): show the returned `source.displayName`
with the product data.

To seed the local catalog from an Open Food Facts JSONL dump, keeping only products sold in Brazil:

```bash
./gradlew bootJar
java -jar build/libs/*-SNAPSHOT.jar --spring.profiles.active=import \
  --app.catalog.open-facts.importer.file=/path/to/openfoodfacts-products.jsonl.gz
```

The import needs the same environment variables as a normal start, stores products exactly as
lookups do, and stops when it finishes. Running it again updates the same products.

### Label reading

`POST /api/capture/label-readings` receives the lines the device's OCR read from one photographed
shelf label (`SHELF_LABEL`) or produce sign (`PRODUCE_SIGN`), each with its box, and optionally a
crop of the label. With `kind: AUTO` (one photograph button in the app), the server tells a shelf
label from a produce sign and reports its choice in the answer's `kind`; a produce sign also
returns `produceMatch`, the produce item it names. The crop is JPEG or WebP, base64, up to
400 KB. The answer holds candidate prices (at most one `selected`), the printed unit price, the
product name, brand and contents, the printed GTIN, a `confidence`, and warnings. Nothing read is
stored or logged, and nothing read creates a catalog product.

The reading also names the catalog product, so the app needs one request per photo. Send the
barcode the device read in the photo as `printedBarcode`: the server looks it up as a scan would
(`GET /api/catalog/lookup`) and returns the product as `catalogProduct` with `source: PRINTED_CODE`.
Without it and without a scanned product, the GTIN read in the text is looked up instead
(`source: LABEL_TEXT`). The lookup starts before the model is asked and the reading waits for it at
most `CAPTURE_CATALOG_LOOKUP_TIMEOUT` (2 s); a slower lookup finishes in the background, so the
product is in the catalog for the next scan. A `context.skuId` that is unknown or no longer active
is ignored rather than refused.

Deterministic rules always run. With `CAPTURE_INTERPRETER=llm`, a language model also reads the
label through a provider-neutral layer (`integration/llm`); the provider is chosen by
`CAPTURE_LLM_PROVIDER` (`gemini`, with `GEMINI_API_KEY` and `CAPTURE_GEMINI_MODEL`, default
`gemini-3.5-flash-lite`). The model's reading is checked against the OCR text: a price the text does
not show is never preselected (`PRICE_NOT_IN_TEXT`), a value printed as a unit or loyalty price
keeps that role, and confidence is computed by the server. Timeouts (`CAPTURE_LLM_TIMEOUT`, 4 s),
provider errors, a circuit breaker, and the limits `CAPTURE_LLM_USER_HOURLY` (20),
`CAPTURE_LLM_USER_DAILY` (60) and `CAPTURE_LLM_GLOBAL_DAILY` (400) all fall back to the rules
(`interpreter: RULES`) instead of failing.

Every reading answers with a `Server-Timing` header (`rules`, `model`, `lookup`, `total`, in
milliseconds), and the log line carries the same times.

### Produce

Loose fruits and vegetables are named from a reference list, not from the catalog:
`GET /api/capture/produce` returns about 30 species and their varieties, with regional synonyms
(macaxeira and aipim for mandioca), a category and the unit they are usually sold by. Send an item's
`slug` as `produceSlug` when adding a line without `skuId` or `barcode`: the line takes the item's
name unless `name` is sent, shows it under `produce`, and keeps its category in purchase history.
An unknown slug returns 400 `UNKNOWN_PRODUCE_ITEM`.

The app recognizes produce from a photo on the device; the photo never reaches the server.
`GET /api/capture/models/produce` describes the model to run: its version, SHA-256 and size, the
labels in output order (produce species plus `other`, "not found"), the input tensor and the
probability thresholds for preselecting and suggesting. The active model is the bundle metadata in
`src/main/resources/capture/produce-model/` (`manifest.json` and `labels.json`, copied unchanged
from a release of the Mercado-ML repository): changing the model is a change to those files.
When the version differs from the one in use, the app asks
`GET /api/capture/models/produce/{version}/download` for a signed link, downloads the file without
an Authorization header, and checks the SHA-256 before switching. With
`PRODUCE_MODEL_STORE=github`, the server asks GitHub for that link with `GITHUB_MODELS_TOKEN`, a
fine-grained token with read-only Contents access to `smart-mercado-project/Mercado-ML`; the file
goes from GitHub to the device and never through this server. With the default `none`, the model is
described but its download returns 503 `PRODUCE_MODEL_UNAVAILABLE`. Only the active version can be
downloaded (404 `PRODUCE_MODEL_NOT_FOUND` otherwise).

A line recognized from a photo is added with `entryMethod: PRODUCE_CAMERA`, the confirmed
`produceSlug`, and `captureFeedback` (`modelVersion`, the model's top `suggestedLabel`, and its
`confidence` from 0 to 1). The server stores that answer in `capture_events`, apart from the user and
the line and with only the day, to measure how often the model's first answer is accepted.
When the shopper renames the item, the line goes without `produceSlug` and still carries
`captureFeedback`: the event is stored with no chosen item, which counts as a rejected suggestion.
`captureFeedback` with any other entry method returns 400 `INVALID_CART_ITEM`.

Use Gemini only on a Google Cloud project with billing enabled (the paid tier does not use prompts
to improve Google products), and set a daily request quota on the Generative Language API as the
hard spending cap; budget alerts only notify.

### Domain model

The database schema includes users with their name and default budget, pending sign-ups, reference dimensions and units, stores and categories, products and sellable SKUs, external catalog sources and lookups, identifiers, comparison measures, private price observations, reusable shopping lists, one-active-session-per-user enforcement, cart snapshots, substitutions, and immutable purchase snapshots.

The baseline seeds base conversions for mass, volume, length, unit count, package count, washes, and servings; Mercadô's product category taxonomy (12 roots, 58 subcategories); and the per-kilogram and per-litre comparison groups. It does not seed products.

### Operations and documentation

- `/actuator/health` reports application health.
- `/actuator/health/liveness` and `/actuator/health/readiness` expose health probes.
- `/actuator/prometheus` exposes Prometheus metrics and requires authentication in the default security configuration.
- `/docs` provides the interactive API reference.
- `/api` serves the OpenAPI document.

## Configuration and local data

`.env.example` documents the local environment variables. The helper creates `.env` from that file when needed, and `.env` is ignored by Git. Do not commit production credentials or use the example secrets outside a local development environment.

The local PostgreSQL setup uses separate roles for application queries and Flyway migrations. The database initialization script creates the roles and grants their privileges when the PostgreSQL volume is first initialized. If you change database credentials after initialization, update the roles in PostgreSQL or recreate the local volume.

A development-only seeder can create a demo user. It is enabled by the local Compose configuration, does not overwrite an existing user, and is disabled in the Render service configuration. Configure it with `SEED_ENABLED`, `SEED_USER_EMAIL`, and `SEED_USER_PASSWORD`; the values in `.env.example` create `developer@example.test` with the password `password123@`. To populate 15 backdated purchases over the last 6 months for that demo user (so the Smart History chart and summary have data across all period filters without adding a Flyway migration), run `python3 ./scripts/seed-demo-purchases.py` after starting the Compose stack.

Push notifications are configured with `PUSH_PROVIDER`, `FIREBASE_CREDENTIALS_JSON`, `PUSH_IDLE_REMINDER_HOURS`, `PUSH_REMINDER_URL_TEMPLATE`, and `PUSH_IDLE_REMINDER_CHECK_INTERVAL` (how often the reminder job runs, default `PT10M`); see `.env.example`.

Flyway migrations live in `src/main/resources/db/migration`. V1–V5 form the initial baseline and replace the earlier template migrations; subsequent changes use new versioned migrations. The baseline requires a fresh or deliberately reset database; an existing database with the old Flyway history must be reset before it is deployed. Back up any data that must be retained before resetting it. Do not edit migrations already applied to shared environments. Hibernate validates the schema and does not manage schema changes at runtime.

## Authentication configuration

Passwords are stored using BCrypt. Access tokens are signed with HS256 and validated for issuer, audience, and expiration. The signing key is provided as Base64 configuration and must decode to at least 256 bits.

Configure the access-token lifetime with `JWT_ACCESS_TOKEN_TTL` (seconds), the absolute session lifetime with `REFRESH_SESSION_TTL_SECONDS` (seconds), and expired-session history retention with `REFRESH_TOKEN_CLEANUP_RETENTION_SECONDS`. A scheduled cleanup removes expired session and refresh-token records after the retention period. The default absolute session lifetime is 90 days; there is no inactivity timeout.

For browser clients, configure `CORS_ALLOWED_ORIGINS` with exact trusted origins. CORS is not
needed by native clients. Configure HTTPS at the public deployment boundary.

The backend includes access-token validation, refresh rotation, reuse detection, per-device
logout, and user-wide logout. Password recovery, multi-factor authentication, login rate
limiting, and business-role authorization remain application-specific additions.

## Project structure

```text
src/main/java/com/mercado/backend/
  auth/
    api/          HTTP controllers, request/response DTOs, and mappers
    application/  registration, login, token issuance, and session renewal use cases
    model/        user, authentication session, and refresh token entities
    repository/   user, session, and refresh-token persistence
    config/       development user seeder
  common/
    api/          HTTP error responses using RFC 9457 Problem Details
    application/  application exceptions
    repository/   accent-insensitive text search shared by catalog and history
  config/         Spring Security, OpenAPI, and clock configuration
  catalog/        products, SKUs, identifiers, lookup, search, and the external-catalog port
  history/        purchase completion, digital receipts, Smart History summary, and item history
  measurement/    dimensions, units, and unit conversion
  notification/   push devices (FCM tokens), the sender port, and token cleanup
  shopping/       shopping sessions, cart, pricing, substitutions and idle-trip reminder
  planning/model/ reusable shopping lists and list items
  pricing/        private price observations and normalized product comparisons
  user/           the authenticated user's profile (name and default budget)
  capture/        label reading (rules, model validation, checks, interpreter port) and the
                  produce reference list
  store/model/    store references
  integration/    replaceable adapters: openfacts/ and none/ (catalog and push), brevo/ (mail),
                  llm/ (provider-neutral label prompt), gemini/ (its Gemini client)
                  and firebase/ (push)
src/main/resources/db/migration/
src/main/resources/integration/openfacts/categories.yml  Open Facts tags to Mercadô categories
tests/                     tests grouped by kind (see Build and tests)
docker/                    local PostgreSQL initialization
.devcontainer/             development container configuration
.github/workflows/ci.yml   GitHub Actions workflow
```

The code is organized by feature and layer. External systems are reached only through ports defined in the core; adapters live in `integration/` and can be replaced by configuration, which ArchUnit rules enforce. The `api` packages translate HTTP requests and responses; `application` coordinates use cases; `model` contains the JPA entities; and `repository` handles persistence. Since this is a JSON REST API, response DTOs represent the API view; the project does not include server-rendered HTML views.

## Build and tests

Run the full Gradle verification locally:

```bash
./gradlew check bootJar
```

Tests live in `tests/`, grouped by kind rather than by production package:

```text
tests/java/com/mercado/backend/
  architecture/  ArchUnit dependency rules (layers and the external-catalog boundary)
  unit/          pure domain logic: GTINs, unit conversion, cart pricing, Open Facts mapping,
                 label reading rules, model validation, and usage limits
  adapters/      the Open Facts and Gemini adapters over real HTTP against a local server
  evaluation/    the manual label-reading evaluation (`./gradlew captureEval`)
  migrations/    upgrades of databases that already ran earlier migrations
  flows/         HTTP flows against PostgreSQL (Testcontainers), one class per user journey
  support/       shared base class, request helpers, GTIN generator, fake external catalog
tests/resources/openfacts/  responses recorded from the real Open Facts databases
tests/resources/gemini/     Gemini-shaped responses for the Gemini client tests
tests/resources/capture/labels/  recorded labels for the label-reading evaluation
```

The flow tests start PostgreSQL with Testcontainers and exercise Flyway migrations, Hibernate schema validation, authentication, the shopping session and cart, catalog lookups through the catalog port, purchase completion, history, and substitutions. `PurchaseJourneyFlowTest` replays the prototype's screens request by request. Docker must be available to run these tests.

To compare the rules and the language model on recorded labels, run `./gradlew captureEval`
(with `GEMINI_API_KEY` set to include the model). It writes `build/reports/capture-eval.md` and is
not part of `check`.

Apply the configured Java formatter with:

```bash
./gradlew spotlessApply
```

The CI workflow checks formatting without modifying files.

To exercise the running API over HTTP after `./api all up`, run:

```bash
python3 ./scripts/smoke-test.py
```

## CI and dependency updates

GitHub Actions runs four named jobs on pushes to `dev` and `main`, and on pull requests targeting
either branch, so failures identify the stage:

- **Code Quality** checks Java formatting.
- **Application Tests** runs the test suite, including integration tests against PostgreSQL.
- **Build Application** builds the executable JAR.
- **API Smoke Test** validates Compose, starts the complete stack, and exercises the live API over
  HTTP. It collects service logs on failure and removes the CI containers and volumes afterward.

Renovate proposes updates for Gradle dependencies, the Gradle Wrapper, and GitHub Actions. Updates are reviewed through their proposed changes.

This repository does not include a deployment pipeline. Deployment, release, and environment-specific secret management depend on the platform chosen for the application.
