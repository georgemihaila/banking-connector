# Webhook destination

Source: this app's own contract. There is no external API to fetch, so nothing was fetched from the web.
Written 2026-12-04, Phase 1. Code: `app/src/main/java/com/example/moneymatterconnector/destination/webhook/`.

## Settings

| Field | Key | Required | Notes |
|---|---|---|---|
| Webhook address | `url` | yes | `http://` or `https://`. Redirects are not followed. |
| Signing secret | `secret` | no | Blank means no signature. Stored as typed. |
| Accounts | `accounts` | no | One name per line. Each name is both the id and the name. |
| Categories | `categories` | no | Same as accounts. |

Test connection checks the address and returns the typed lists. It sends nothing to the server, so a successful
test does not prove the server is reachable. The first real send is the proof.

## Request

- Method and URL: `POST <url>`, exactly as configured.
- Headers: `Content-Type: application/json`, `Accept: application/json`.
- Body: one JSON object per transaction, UTF-8, compact.
- Signature header (only when a secret is set): `X-Signature: sha256=<hex>`.

### Payload (version 1)

```json
{
  "version": 1,
  "externalId": "mmc-k3q9z2x7ab-42",
  "id": 42,
  "type": "EXPENSE",
  "amountMinor": -1250,
  "amount": "-12.50",
  "currency": "RON",
  "merchant": "Shop",
  "cardLast4": "1234",
  "occurredAt": 1700000000000,
  "accountId": "Bank",
  "categoryId": "Food",
  "note": "Card payment at Shop",
  "location": { "latitude": 44.4, "longitude": 26.1 }
}
```

| Field | Type | Meaning |
|---|---|---|
| `version` | integer | Payload version. Currently `1`. |
| `externalId` | string | `mmc-<install id>-<id>`. Stable for one transaction. Use it to ignore repeats. |
| `id` | integer | The app's local transaction id. It restarts if the app is reinstalled, so pair it with `externalId` only within one install. |
| `type` | string | `EXPENSE`, `INCOME` or `TRANSFER`. Transfers are sent as two separate legs, each with its own `externalId`. |
| `amountMinor` | integer | Signed amount in minor units (cents for a 2-decimal currency). Income is positive. Expenses and transfer legs are negative. |
| `amount` | string | The same signed amount in major units with two decimals, e.g. `"-12.50"`. |
| `currency` | string | Currency code, e.g. `RON`. |
| `merchant` | string or null | Merchant name, if one was found. |
| `cardLast4` | string or null | Last four digits of the card, if found. |
| `occurredAt` | integer | Epoch milliseconds, UTC. |
| `accountId` | string or null | The account name the user chose. Null when none was chosen. |
| `categoryId` | string or null | The category name the user chose. Null when none was chosen. |
| `note` | string or null | The original notification text. No length limit is applied. |
| `location` | object or null | `latitude` and `longitude` in degrees, when the phone recorded them. |

Amount and sign: the amount is signed, the same way as the CSV, Google Sheets and Notion destinations.
Income is positive. Expenses and transfer legs are negative. `amount` and `amountMinor` always carry the same sign,
and `type` says which kind of transaction it is. A transfer is sent as two legs, and each leg is negative.

Unknown fields may appear in later versions. Receivers should ignore fields they do not know.

### Versioning

- `version` changes only when a field is removed or changes meaning. Adding a field keeps the same version.
- Version 1 was first described with a positive amount. It was changed to a signed amount while it had no receivers,
  and the version number was kept at 1. Receivers built from this document should read the sign as described above.
- A receiver that understands only version 1 should reject any other value, or accept it knowing the layout may differ.

## Signature (HMAC-SHA256)

When `secret` is set, the app computes:

```
signature = "sha256=" + lowercase_hex( HMAC_SHA256( key = UTF8(secret), message = body_bytes ) )
```

- `body_bytes` are the exact bytes sent in the request body. Verify against the raw body, before any JSON parsing or re-encoding.
- The header name is `X-Signature`.

Receiver check, in Python for illustration:

```python
import hmac, hashlib

expected = "sha256=" + hmac.new(secret.encode(), raw_body, hashlib.sha256).hexdigest()
valid = hmac.compare_digest(expected, request.headers.get("X-Signature", ""))
```

Test vector (RFC 4231, test case 2): key `Jefe`, message `what do ya want for nothing?` gives
`sha256=5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843`.

## Responses

| Response | Result in the app |
|---|---|
| 2xx | Sent. If the body is a JSON object with an `id` field, that value is stored as the remote id. Otherwise none is stored. |
| 3xx | Failed. Redirects are not followed. |
| 4xx, 5xx | Failed, with the status code in the reason. The item stays queued and is retried with backoff. |
| No connection or timeout | Failed and retried with backoff. |

Timeouts: 10 s to connect, 20 s to read, 20 s to write.

## Idempotency and retries

A retry sends the same `externalId`. A receiver that stores transactions should upsert on `externalId`, so a retry
after a timeout does not create a second row.

## Rate limits

None are imposed by the app. The outbox sends queued items one by one, with backoff after a failure.
The receiver can impose its own limits.

## Not included

- No catalog is fetched. Accounts and categories are the names the user types.
- No request is sent by Test connection.
