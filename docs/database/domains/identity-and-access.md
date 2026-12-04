# Domain: identity and access

[Back to the database overview](../mercado-database.md)

This domain represents who uses Mercadô, their name and default-budget preference, sign-ups
waiting for email confirmation, password-reset codes, and authenticated access by device. An authentication session is
not a shopping session. Users own their personal shopping data; authentication records control
access.

## Domain map

| Table | Concept | Main relationship |
| --- | --- | --- |
| users | Authenticated user with name and default-budget preference | Owns personal shopping data |
| pending_registrations | Sign-up waiting for its emailed code | Becomes a user once confirmed |
| password_reset_codes | A user's current password-reset code and hourly send count | One row per user |
| auth_sessions | Access from a device | A user may have independent access sessions |
| auth_refresh_tokens | Access renewal chain | Each token belongs to an access session |

![Identity and access relationships](../../diagrams/identity-access.svg)

The diagram counts rows, not devices known to the product. A user can have multiple independent
authentication sessions. The refresh-token successor
pointer is explained below because it represents a rotation chain inside one session.

## users — user

A user is the identity that authenticates a person and owns their private resources. It also
holds the person's name and an optional default-budget preference.

**One row represents:** one login identity. Other personal resources refer back to this user as
their owner.

| Field | Stored form | Meaning |
| --- | --- | --- |
| id | UUID<br>required<br>PK | UUID identifying the user. |
| first_name | VARCHAR(255)<br>required | First word of the name given at sign-up. |
| last_name | VARCHAR(255)<br>required | Rest of the name; empty when the name has one word. |
| email | VARCHAR(254)<br>required | Address used as the login identifier; unique across users. |
| password_hash | VARCHAR(100)<br>required | Protected password representation; never a readable password. |
| default_budget_amount | NUMERIC(14, 2)<br>optional | Optional suggested initial ceiling for a shopping session; it cannot be negative. |
| created_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the user was created. |
| updated_at | TIMESTAMP(6) WITH TIME ZONE<br>optional | Time the name or default budget last changed. |
| accepted_terms_version | VARCHAR(32)<br>optional | Version of the terms of use and privacy policy the user accepted, as sent by the app (a date, `YYYY-MM-DD`). Null when the user never accepted. |
| accepted_terms_at | TIMESTAMP(6) WITH TIME ZONE<br>optional | Time of the acceptance; set together with the version. |

### Relationships and rules

- A user may own several lists, shopping sessions, and purchases.
- Authorization must check the user that owns a personal resource; knowing a UUID does not
  grant access.
- Email must be normalized consistently by the identity flow. Uniqueness alone does not define
  the rules for case, spaces, or aliases.

- The default budget is a preference. A session stores its own budget, which may be initialized
  from this preference and may differ, be absent, or be edited. The phrase “monthly budget” in
  interface material does not turn this field into an accounting period budget.
- Accounts created before names existed received the email local part as first name and an empty
  last name during the V9 migration.
- Sign-up requires accepting the terms. The version is recorded as the app sends it; the backend
  does not check it against a list of known versions, so an outdated app can still sign up and the
  record shows which text it displayed. The acceptance time is the moment the emailed code is
  confirmed, when the account starts to exist, not the moment the sign-up was submitted.
- Version and time are either both set or both null. Null means the account never accepted any
  terms (for example, the development seed user). The accounts that existed before V12 were all
  test accounts and were marked as accepting version `2026-11-07`.

## pending_registrations — sign-up waiting for confirmation

A sign-up first creates a pending registration and emails a six-digit code. The user row is created
only when the code is confirmed, so an unconfirmed email never becomes an account.

**One row represents:** one sign-up in progress for one email address.

| Field | Stored form | Meaning |
| --- | --- | --- |
| id | UUID<br>required<br>PK | Pending-registration identifier. |
| first_name | VARCHAR(255)<br>required | First name given at sign-up. |
| last_name | VARCHAR(255)<br>required | Rest of the name given at sign-up. |
| email | VARCHAR(254)<br>required | Normalized email; unique among pending registrations. |
| password_hash | VARCHAR(100)<br>required | Protected password, moved to the user on confirmation. |
| code_hash | VARCHAR(100)<br>required | Protected confirmation code; the code itself is never stored. |
| validation_attempts | INTEGER<br>required | Wrong codes entered; too many attempts delete the pending registration. |
| expires_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time after which the code is no longer accepted. |
| last_sent_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the code was last emailed; limits how often it can be resent. |
| accepted_terms_version | VARCHAR(32)<br>required | Terms version accepted with the latest sign-up request; copied to the user on confirmation. |

### Relationships and rules

- A pending registration has no foreign keys: it is not a user until confirmed.
- Confirming the code creates the user and deletes the pending registration in one operation.
- Repeating the sign-up for the same email replaces the name, password, and accepted terms version.
- Code expiry, attempt limits, and resend intervals are application responsibilities.

## password_reset_codes — password recovery

Password recovery emails a six-digit code. The user enters it in the app, which checks it and then
sends it again with the new password.

**One row represents:** the current reset code of one user and how many codes were sent in the
current hour. A new request replaces the code in the same row.

| Field | Stored form | Meaning |
| --- | --- | --- |
| user_id | UUID<br>required<br>PK, FK → users.id / delete CASCADE | User recovering the password. |
| code_hash | VARCHAR(100)<br>required | Protected code; the code itself is never stored. |
| failed_attempts | INTEGER<br>required | Wrong codes entered for the current code; cannot be negative. |
| expires_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time after which the code is no longer accepted. |
| last_sent_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the current code was emailed; limits how often a new one can be sent. |
| send_window_started_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Start of the one-hour window that limits how many codes are sent. |
| send_count | INTEGER<br>required | Codes sent in the current window; at least one. |

### Relationships and rules

- The primary key allows one code per user: requesting a new code invalidates the previous one.
- A code is valid for 10 minutes and five attempts. An exhausted or expired code stays in the row,
  so failing does not reset the hourly limit; the row is deleted when the password is reset, or by
  the scheduled cleanup once the code has expired and the hour has passed.
- At most one code every 30 seconds and five codes per hour are sent. Requests over these limits,
  and requests for unknown emails, receive the same response and send nothing.
- Code expiry, attempt and send limits, and the matching of a code to its hash are application
  responsibilities. Resetting the password revokes the user's active access sessions.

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
- Authentication sessions do not store a device name, location, or hardware identifier. The only
  device data in the model is the push token kept in `push_devices` (see [Notifications](notifications.md)).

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

## What the database guarantees

| Guarantee | Effect |
| --- | --- |
| Unique user email | Two user rows cannot store the same email value. Normalization rules such as trimming or case folding still belong to the identity flow. |
| Non-negative default budget | A user's default budget cannot be negative. |
| Whole terms acceptance | A user stores both the accepted terms version and its time, or neither. |
| Unique pending email | Only one pending registration can exist per email. |
| One reset code per user | A user has at most one password-reset row; its attempt count cannot be negative and its send count is at least one. |
| Unique refresh-token hash | A stored token hash cannot be repeated. |
| Session and token references | Each access session belongs to a user; each refresh token belongs to an access session. |
| Token successor reference | A non-null successor must point to an existing token. Deleting that successor sets the pointer to null. |

Authentication sessions are dependent records. Push devices are also dependent records
and are deleted with the user. Shopping history and authored price observations retain
their user reference, so the database prevents deleting a user while those records
exist. A user can be deleted only after dependent records have been handled according
to their ownership and retention rules.

Password hashing, token rotation, expiration, reuse detection, and authorization are application
responsibilities. The database stores the records and enforces their references; it does not
perform those authentication operations.

## Ownership and access rules

A user owns their shopping lists, shopping sessions, and completed purchases. The
backend must authorize every operation against the authenticated user's ID; a UUID supplied by a
client does not establish ownership. A user's default budget is a preference; each
shopping session stores its own budget value.

Price observations are attributed to their author and remain private to that user. The
database records the author; catalog and pricing operations must also enforce owner-only access.
Device names and hardware metadata are not part of the Mercadô domain model; the push token and
platform in [Notifications](notifications.md) are the only device data.

## See also

- [Database overview](../mercado-database.md)
- [Planning and active shopping](planning-and-shopping.md)
- [Purchase history](purchase-history.md)
- [Catalog and pricing](catalog-and-pricing.md)
