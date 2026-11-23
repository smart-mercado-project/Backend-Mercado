# Domain: notifications

[Back to the database overview](../mercado-database.md)

This domain represents the devices a user has registered to receive push notifications. The first
notification built on it reminds a shopper of a shopping session left untouched. A push device is
not an authentication session: one lets Mercadô notify the user, the other authorizes API access.

## Domain map

| Table | Concept | Main relationship |
| --- | --- | --- |
| push_devices | An app installation registered to receive push notifications | Owned by a user |

The reminder state lives with the trip it concerns, in `shopping_sessions`
(`last_activity_at` and `idle_reminder_sent_at`); see
[Planning and active shopping](planning-and-shopping.md).

## push_devices — registered device

A push device is the Firebase Cloud Messaging (FCM) registration token of one installation of the
app, together with the account it currently belongs to.

**One row represents:** one device token registered by one user. A user may have several devices.

| Field | Stored form | Meaning |
| --- | --- | --- |
| id | UUID<br>required<br>PK | Identifier of the registration. |
| user_id | UUID<br>required<br>FK → users.id / delete CASCADE | User that receives the notifications sent to this token. |
| token | VARCHAR(512)<br>required | FCM registration token; unique across all rows. |
| platform | VARCHAR(20)<br>required | Platform of the device. The only value is `ANDROID`. |
| created_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the token was first registered. |
| last_seen_at | TIMESTAMP(6) WITH TIME ZONE<br>required | Time the token was last registered or refreshed by the app. |

### Relationships and rules

- A token identifies one app installation, so it is unique. Registering a token that already
  exists refreshes `last_seen_at` instead of creating a second row.
- When a token registered by one account is registered by another, the row moves to the new
  user: the device changed accounts and must not keep notifying the previous one.
- Removing a token is allowed only for its owner. A token that is unknown or belongs to another
  user is reported as not found, so a client cannot discover other users' tokens.
- A token that FCM rejects for good (unregistered, registered to another sender, or malformed) is
  deleted the next time a notification is sent to it.
- Logging out from every device (`logout-all`) or resetting the password deletes all of the user's
  tokens. Logging out of one device does not delete its token unless the app removes it.
- Tokens are credentials for sending notifications to a device: the application does not write
  them to its logs. `DELETE /api/me/push-devices/{token}` carries the token in the path, so it can
  appear in access logs kept outside the application.
- No device name, model, location, or hardware identifier is stored; the token and the platform
  are the only device data.
- `last_seen_at` is not a heartbeat. No scheduled cleanup removes tokens by age; they disappear
  when FCM rejects them for good, when the user logs out everywhere or resets the password, or
  when the user is deleted.

## Runtime flow

1. `POST /api/me/push-devices` registers or refreshes a token for the authenticated user.
2. `DELETE /api/me/push-devices/{token}` removes it.
3. A scheduled job looks for `ACTIVE` shopping sessions whose `last_activity_at` is older than the
   configured number of hours, whose `idle_reminder_sent_at` is empty, and whose owner has at
   least one device. Sessions without a device wait until one is registered.
4. For each one, the job reserves the reminder by setting `idle_reminder_sent_at` with a
   conditional update, so only one run (or one application instance) sends it. It then notifies
   every device of the session's owner, with a `url` that opens the cart.
5. If no device received the notification because of a temporary FCM failure, the reservation is
   released and the next run tries again. Otherwise the session is never reminded again: one
   delivery, or one attempt that failed for good, uses up the reminder.

The job only runs when a push provider is configured. Without one, the sender does nothing and
the reminder state is left untouched.

## What the database guarantees

| Guarantee | Effect |
| --- | --- |
| Unique token | The same FCM token cannot be stored twice. |
| User reference | Each device belongs to an existing user. Deleting the user deletes their devices. |
| Required fields | A device always has a token, a platform, and both timestamps. |

The supported platform values, token validation, the move of a token between accounts, ownership
checks on removal, the removal of tokens FCM rejects for good, and the reminder rules
(idle time, completed and cancelled sessions, at most once per session) are application
responsibilities. The database stores the rows and enforces their references.

## See also

- [Database overview](../mercado-database.md)
- [Identity and access](identity-and-access.md)
- [Planning and active shopping](planning-and-shopping.md)
