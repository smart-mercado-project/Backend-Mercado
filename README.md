# Mercadô Backend

Mercadô REST backend, prepared to support the grocery-shopping domain.

The repository includes the JWT authentication API and a persistent model for users, catalog, prices, shopping lists, active shopping sessions, carts, substitutions, and purchase history.

## What’s included

- Spring Boot REST API with request validation and RFC 9457 Problem Details.
- PostgreSQL with a five-step Flyway baseline for the Mercadô data model.
- JWT access-token authentication and BCrypt password hashing.
- Scalar API reference backed by an OpenAPI specification.
- Spring Boot Actuator health checks and Prometheus metrics.
- Docker Compose for local API and database development.
- A Dev Container that prepares the development environment and downloads dependencies.
- Gradle Wrapper, a version catalog, Lombok, and Spotless formatting.
- Integration tests using a real PostgreSQL database through Testcontainers.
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

The helper creates `.env` from `.env.example` if it does not exist. Review `.env` and use local-only credentials for development. If `.env` already exists, the helper preserves it; add or update `DB_ADMIN_USER`, `DB_ADMIN_PASSWORD`, and `DB_PORT` as needed.

By default, the API is available at:

- API base URL: `API_URL`
- Scalar API reference: `${API_URL}/docs`
- OpenAPI document: `${API_URL}/api`
- Domain model guide: `${API_URL}/docs/domain-model.html`
- PostgreSQL from the host: `localhost:15432`

The Compose setup waits for PostgreSQL to become healthy before starting the API. Flyway applies pending migrations when the application starts.

### API helper commands

```bash
./api db up       # Start only the database
./api all up      # Build and start the API and database
./api all down    # Stop the services and keep the database volume
./api help        # Show available commands
```

The PostgreSQL cluster uses its own `postgres_data` volume. Existing database data is not copied automatically when changing database engines; export and import it separately if it must be preserved. To remove the PostgreSQL database and its data, run `docker compose down --volumes` from the project directory.

## Dev Container

Open this repository in VS Code and select **Dev Containers: Reopen in Container**.

The Dev Container uses the existing checkout as its workspace, prepares a local `.env` file, and downloads the project dependencies. Gradle uses a persistent cache volume. The post-create setup starts the database; start the API and database together when you are ready to run the application:

```bash
./api all up
```

The container includes Docker tooling for running the project’s Compose services. Git operations use the mounted checkout and the credentials forwarded by the Dev Containers setup on the host.

## Example API

### Authentication

- `POST /api/authentication/register` creates a user and starts a device session.
- `POST /api/authentication/login` starts a new device session.
- `POST /api/authentication/refresh` rotates the refresh token and returns a new access and refresh token.
- `POST /api/authentication/logout` revokes the device session identified by a refresh token in the request body.
- `POST /api/authentication/logout-all` revokes every session for the authenticated user.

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

### Domain model

The database schema includes user profiles, reference dimensions and units, stores and categories, products and sellable SKUs, identifiers, comparison measures, private price observations, reusable shopping lists, one-active-session-per-user enforcement, cart snapshots, substitutions, and immutable purchase snapshots.

The reference-data seed defines base conversions for mass, volume, length, unit count, package count, washes, and servings. It does not seed products or categories.

### Operations and documentation

- `/actuator/health` reports application health.
- `/actuator/health/liveness` and `/actuator/health/readiness` expose health probes.
- `/actuator/prometheus` exposes Prometheus metrics and requires authentication in the default security configuration.
- `/docs` provides the interactive API reference.
- `/api` serves the OpenAPI document.

## Configuration and local data

`.env.example` documents the local environment variables. The helper creates `.env` from that file when needed, and `.env` is ignored by Git. Do not commit production credentials or use the example secrets outside a local development environment.

The local PostgreSQL setup uses separate roles for application queries and Flyway migrations. The database initialization script creates the roles and grants their privileges when the PostgreSQL volume is first initialized. If you change database credentials after initialization, update the roles in PostgreSQL or recreate the local volume.

A development-only seeder can create a demo user. It is enabled by the local Compose configuration, does not overwrite an existing user, and is disabled in the Render service configuration. Configure it with `SEED_ENABLED`, `SEED_USER_EMAIL`, and `SEED_USER_PASSWORD`.

Flyway migrations live in `src/main/resources/db/migration`. The current V1–V5 files form a clean initial baseline and replace the earlier template migrations. They require a fresh or deliberately reset database; an existing database with the old Flyway history must be reset before this baseline is deployed. Back up any data that must be retained before resetting it. After this baseline is applied, add a new versioned migration for each schema change and do not edit migrations already applied to shared environments. Hibernate validates the schema and does not manage schema changes at runtime.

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
  config/         Spring Security and OpenAPI configuration
  catalog/model/     products, SKUs, identifiers, categories, comparisons
  history/model/     purchases and immutable purchase lines
  measurement/model/ dimensions and units
  planning/model/    reusable shopping lists and list items
  pricing/model/     user-submitted price observations
  profile/model/     user profile
  shopping/model/    shopping sessions, checklist, cart, substitutions
  store/model/       store references
src/main/resources/db/migration/
src/test/                  integration tests
docker/                    local PostgreSQL initialization
.devcontainer/             development container configuration
.github/workflows/ci.yml   GitHub Actions workflow
```

The code is organized by feature and layer. The `api` packages translate HTTP requests and responses; `application` coordinates use cases; `model` contains the JPA entities; and `repository` handles persistence. Since this is a JSON REST API, response DTOs represent the API view; the project does not include server-rendered HTML views.

## Build and tests

Run the full Gradle verification locally:

```bash
./gradlew check bootJar
```

The integration tests start PostgreSQL with Testcontainers and exercise Flyway migrations, Hibernate schema validation, registration and login, refresh-token rotation and replay detection, JWT validation, validation errors, and OpenAPI endpoints. Docker must be available to run these tests.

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

GitHub Actions runs on pushes and pull requests. It:

1. Builds and verifies the application, including integration tests against PostgreSQL.
2. Validates the Compose configuration.
3. Builds and starts the complete local stack.
4. Runs an HTTP smoke test against the live API.
5. Collects service logs on failure and removes the CI containers and volumes afterward.

Renovate proposes updates for Gradle dependencies, the Gradle Wrapper, and GitHub Actions. Updates are reviewed through their proposed changes.

This repository does not include a deployment pipeline. Deployment, release, and environment-specific secret management depend on the platform chosen for the application.
