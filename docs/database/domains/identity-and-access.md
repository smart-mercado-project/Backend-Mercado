# Domain: identity and access

[Back to the database overview](../mercado-database.md)

This domain represents who uses Mercadô, basic profile preferences, and authenticated access by
device. An authentication session is not a shopping session. Users own profiles and personal
shopping data; authentication records control access.

## Domain map

| Table | Concept | Main relationship |
| --- | --- | --- |
| users | Authenticated user | Owns the profile and personal shopping data |
| user_profiles | Basic preferences | Zero or one profile per user |
| auth_sessions | Access from a device | A user may have independent access sessions |
| auth_refresh_tokens | Access renewal chain | Each token belongs to an access session |
| password_reset_tokens | Password recovery token | Belongs to a user; time-limited and single-use |

```mermaid
erDiagram
    USERS ||--o| USER_PROFILES : has
    USERS ||--o{ AUTH_SESSIONS : opens
    AUTH_SESSIONS ||--o{ AUTH_REFRESH_TOKENS : issues
    USERS ||--o{ PASSWORD_RESET_TOKENS : requests
```

The diagram counts rows, not devices known to the product. A user can have no profile or one
profile, and can have multiple independent authentication sessions. The refresh-token successor
pointer is explained below because it represents a rotation chain inside one session.

## users — user

A user is the identity that authenticates a person and owns their private resources. The
email address belongs to the user, not the profile.

**One row represents:** one login identity. Other personal resources refer back to this user as
their owner.

| Field | Stored form | Meaning |
| --- | --- | --- |
| id | UUID<br>required<br>PK | UUID identifying the user. |
| email | VARCHAR(254)<br>required | Address used as the login identifier; unique across users. |
| password_hash | VARCHAR(100)<br>required | Protected password representation; neither a readable password nor profile data. |
| created_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the user was created. |

### Relationships and rules

- A user may have zero or one user_profile. The profile table uses the user identifier as
  its own identity.
- A user may own several lists, shopping sessions, and purchases.
- Authorization must check the user that owns a personal resource; knowing a UUID does not
  grant access.
- Email must be normalized consistently by the identity flow. Uniqueness alone does not define
  the rules for case, spaces, or aliases.

Keep authentication identity separate from profile preferences. Email and password credentials
belong to `users`; display name and default-budget preference belong to `user_profiles`.

## user_profiles — profile

The profile contains a display name and the default budget suggested when a new shopping session
starts. It is not a monthly accounting budget.

**One row represents:** the current preference record for one user; the user identifier is
also the profile's primary key.

| Field | Stored form | Meaning |
| --- | --- | --- |
| user_id | UUID<br>required<br>PK<br>FK → users.id / delete CASCADE | Profile identity and reference to the owning user. |
| name | VARCHAR(160)<br>required | Profile display name. |
| default_budget_amount | NUMERIC(14, 2)<br>optional | Optional suggested ceiling for a future session; it cannot be negative. |
| updated_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the profile was last changed. |

### Relationships and rules

- The user-to-profile relationship is one-to-zero-or-one; each profile belongs to exactly one
  user.
- The default budget is a preference. A session stores its own budget, which may differ, be
  absent, or be edited.
- The phrase “monthly budget” in interface material does not turn this field into an accounting
  period budget.

`default_budget_amount` is a user preference. A shopping session copies it when appropriate and
then owns its independent `budget_amount`. Profile creation belongs to the user flow and does not
change ownership of the shopping session.

## auth_sessions — access session

An access session represents renewable authorization for a device. It records expiry and
revocation; it does not represent a shopping trip.

**One row represents:** one authenticated access lifecycle. Logging in on another device creates
another row for the same user.

| Field | Stored form | Meaning |
| --- | --- | --- |
| id | UUID<br>required<br>PK | Access-session identifier. |
| user_id | UUID<br>required<br>FK → users.id / delete CASCADE | User authenticated on the device. |
| created_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the access session was created. |
| expires_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Absolute expiry time. |
| revoked_at | TIMESTAMP(6) WITH TIME ZONE<br>optional | Revocation time; absent while the session is not revoked. |

### Relationships and rules

- An access session belongs to one user; a user can have independent sessions.
- Revoking a session prevents further renewal for that device.
- Its expiry is distinct from the state of a ShoppingSession.
- The model does not store a device name, location, or hardware identifier.

## auth_refresh_tokens — renewal history

This table represents token rotation for an access session. The token delivered to a client should
not be stored in readable form.

**One row represents:** one issued refresh-token credential, stored by its hash, within one
authentication session.

| Field | Stored form | Meaning |
| --- | --- | --- |
| id | UUID<br>required<br>PK | Identifier of the token record. |
| session_id | UUID<br>required<br>FK → auth_sessions.id / delete CASCADE | Access session that owns the token. |
| token_hash | VARCHAR(64)<br>required | Unique hash of the opaque token presented by the client. |
| created_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the token was issued. |
| consumed_at | TIMESTAMP(6) WITH TIME ZONE<br>optional | Optional time it became unusable during rotation. |
| replaced_by_id | UUID<br>optional<br>FK → auth_refresh_tokens.id / delete SET NULL | Optional reference to the successor token in the rotation chain. |

### Relationships and rules

- Each token belongs to an auth_session; a session can accumulate token-rotation records.
- Rotation replaces the earlier credential. Reusing a consumed credential is a signal that the
  authentication policy must handle.
- replaced_by_id records succession between tokens; it does not create a new session.
- Removing a successor may clear the historical pointer without making its predecessor valid
  again.

### Example: one user, two devices, and a rotated token

Ana registers `developer@example.test`. `users` stores the login identity and password hash.
`user_profiles` may store a display name and a suggested default budget of BRL 250.00. If Ana
starts a trip with a BRL 180.00 ceiling, that value belongs to `shopping_sessions`; it does not
change her profile preference.

When Ana logs in on her phone, one `auth_sessions` row is created and its initial refresh token is
represented by a hash in `auth_refresh_tokens`. A successful rotation marks the old token as
consumed and points it to its successor. Logging in on a tablet creates another authentication
session and another token chain. Revoking the phone session does not cancel a shopping trip or
revoke the tablet session.

## password_reset_tokens — password recovery token

This table stores single-use, time-limited tokens issued when a user requests password recovery.
The raw token sent to the user's email is never stored in readable form.

**One row represents:** one issued password reset credential, stored by its SHA-256 hash, for a user.

| Field | Stored form | Meaning |
| --- | --- | --- |
| id | UUID<br>required<br>PK | Identifier of the reset token record. |
| user_id | UUID<br>required<br>FK → users.id / delete CASCADE | User requesting password recovery. |
| token_hash | VARCHAR(64)<br>required | Unique SHA-256 hash of the opaque reset token sent via email. |
| created_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the token was requested and generated. |
| expires_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Expiration time (15-30 minute TTL). |
| consumed_at | TIMESTAMP(6) WITH TIME ZONE<br>optional | Time the token was consumed to set a new password. |

### Relationships and rules

- Each password reset token belongs to one user.
- A token is single-use only: setting `consumed_at` invalidates further reset attempts.
- Tokens older than `expires_at` are rejected with HTTP 400 Bad Request.
- When a password reset succeeds, all existing active authentication sessions for that user are revoked.


## What the database guarantees

| Guarantee | Effect |
| --- | --- |
| Unique user email | Two user rows cannot store the same email value. Normalization rules such as trimming or case folding still belong to the identity flow. |
| Profile key and user reference | At most one profile can exist per user, and every profile points to an existing user. |
| Unique refresh-token hash | A stored token hash cannot be repeated. |
| Session and token references | Each access session belongs to a user; each refresh token belongs to an access session. |
| Token successor reference | A non-null successor must point to an existing token. Deleting that successor sets the pointer to null. |

User profiles and authentication sessions are dependent records. Shopping history and authored
price observations retain their user reference, so the database prevents deleting a user while
those records exist. A user can be deleted only after dependent records have been handled according
to their ownership and retention rules.

Password hashing, token rotation, expiration, reuse detection, and authorization are application
responsibilities. The database stores the records and enforces their references; it does not
perform those authentication operations.

## Ownership and access rules

A user owns their profile, shopping lists, shopping sessions, and completed purchases. The
backend must authorize every operation against the authenticated user's ID; a UUID supplied by a
client does not establish ownership. A user's default budget is a profile preference copied into
a shopping session when that session starts, not a shared or personal ledger.

Price observations are attributed to their author and remain private to that user in the MVP. The
database records the author; catalog and pricing operations must also enforce owner-only access.
Device names and device metadata are not part of the Mercadô domain model.

## See also

- [Database overview](../mercado-database.md)
- [Planning and active shopping](planning-and-shopping.md)
- [Purchase history](purchase-history.md)
- [Catalog and pricing](catalog-and-pricing.md)
