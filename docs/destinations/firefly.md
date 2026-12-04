# Firefly III destination

Written 2026-12-04, Phase 3. Code: `app/src/main/java/com/example/moneymatterconnector/destination/firefly/`.

## Sources

- API reference (the site): https://api-docs.firefly-iii.org. Fetched 2026-12-04, but the site answered HTTP 403 to
  automated fetches that day, so its content was not read directly.
- OpenAPI definition, read from the GitHub repo: `firefly-iii/api-docs`, file `dist/firefly-iii-v6.7.8-v1.yaml`
  (the newest released v1 spec at the fetch date, "last generated 2026-11-12"). Same content as the site.
  https://github.com/firefly-iii/api-docs/blob/main/dist/firefly-iii-v6.7.8-v1.yaml
- Server source, for validation rules and search operators: `firefly-iii/firefly-iii` on GitHub, files
  `app/Api/V1/Requests/Models/Transaction/StoreRequest.php` and `app/Support/Search/OperatorQuerySearch.php`.
- Docs for the search syntax: https://docs.firefly-iii.org/how-to/firefly-iii/features/search/ (linked from the spec).
  Not read: 403 on 2026-12-04.

Test fixtures in `app/src/test/.../destination/firefly/` are trimmed by hand from the spec's examples and shapes.

## Auth

- Personal access token, sent as `Authorization: Bearer <token>`. The user creates it in their Firefly III profile.
- The spec also lists OAuth2 (`firefly_iii_auth`). The app does not use it.
- A rejected token returns HTTP 401, which becomes `HttpStatusException`.

## Settings

| Field | Key | Required | Notes |
|---|---|---|---|
| Server URL | `url` | yes | `http://` or `https://`, with or without a path prefix. `/api/v1/...` is appended. Redirects are not followed, so the token never goes elsewhere. |
| Personal access token | `token` | yes | Stored as typed (secret). |

Accounts and categories are remote catalogs. Test connection checks the token by listing the asset accounts and the
categories, and returns both.

## Endpoints used

All requests send `Accept: application/json` and the Bearer header.

### 1. List asset accounts (connect)

`GET /api/v1/accounts?type=asset&active=true&page=<n>`

Paged, 50 per page by default. The app reads pages until `meta.pagination.current_page` reaches `total_pages` (capped at 50 pages).

```json
{
  "data": [
    { "type": "accounts", "id": "2",
      "attributes": { "name": "Checking", "type": "asset", "active": true, "account_role": "defaultAsset" } }
  ],
  "meta": { "pagination": { "total": 1, "count": 1, "per_page": 50, "current_page": 1, "total_pages": 1 } }
}
```

Catalog mapping: `Account(id = data[].id, name = attributes.name)`.

### 2. List categories (connect)

`GET /api/v1/categories?page=<n>`. Paged the same way.

```json
{
  "data": [
    { "type": "categories", "id": "7", "attributes": { "name": "Groceries", "color": null } }
  ],
  "meta": { "pagination": { "total": 1, "count": 1, "per_page": 50, "current_page": 1, "total_pages": 1 } }
}
```

Catalog mapping: `Category(id = data[].id, name = attributes.name)`. Firefly categories have no parent here.

### 3. Duplicate check before each send

`GET /api/v1/search/transactions?query=external_id_is:"mmc-<install id>-<id>"`

Firefly's `external_id` is **not unique** on the server. The store endpoint does not reject a second transaction with
the same external id (checked in `StoreRequest.php`: only `min:1`, `max:255`). Its `error_if_duplicate_hash` option
uses a content hash, not the external id, so it cannot serve as the dedup key. The app therefore searches first.
If a transaction group with that external id already exists, its id is returned and nothing is posted. This covers
a retry after a timeout where the first POST had actually succeeded.

The search response is a `TransactionArray`: `data[0].id` is the transaction group id.

### 4. Create the transaction

`POST /api/v1/transactions`

Expense (and the expense leg of a transfer):

```json
{
  "apply_rules": false,
  "fire_webhooks": true,
  "error_if_duplicate_hash": false,
  "transactions": [
    {
      "type": "withdrawal",
      "date": "2026-12-04T10:15:00+02:00",
      "amount": "12.50",
      "description": "Shop",
      "currency_code": "RON",
      "source_id": "2",
      "destination_name": "Shop",
      "category_id": "7",
      "notes": "Card payment at Shop",
      "external_id": "mmc-k3q9z2x7ab-42"
    }
  ]
}
```

Income:

```json
{
  "transactions": [
    {
      "type": "deposit",
      "date": "2026-12-04T10:15:00+02:00",
      "amount": "100.00",
      "description": "Employer",
      "currency_code": "RON",
      "destination_id": "2",
      "source_name": "Employer",
      "external_id": "mmc-k3q9z2x7ab-43"
    }
  ]
}
```

- `category_id` and `notes` are sent only when set.
- `description` and the merchant name use "Unknown merchant" when the merchant is missing.
- The response is `TransactionSingle`: `data.id` is the transaction group id, returned as the remote id.

## Amount and sign convention

- `amount` is a **positive** decimal string with two decimals (`"12.50"`). The server rejects zero and negative values
  (`IsValidPositiveAmount`, `StoreRequest.php`).
- The direction comes from `type`, not the sign:
  - `EXPENSE` → `withdrawal`, `source_id` = the chosen asset account, `destination_name` = merchant.
  - `INCOME` → `deposit`, `destination_id` = the chosen asset account, `source_name` = merchant.
  - `TRANSFER` → sent as a `withdrawal` leg on the chosen account, the same as MoneyMatter's two-leg model. The
    money-in leg is a separate transaction, sent with its own id.
- Account ids must be asset accounts (`type=asset`). The chosen account is required (`requiresAccount = true`).

## Dedup / idempotency field

- `external_id` = `mmc-<install id>-<transaction id>` (`OutgoingTransaction.externalId`). At most 34 characters, well under the 255 limit.
- The pre-send search (endpoint 3) is what makes a retry safe. The check and the POST are not atomic, so two
  concurrent sends of the same id could both create one. The outbox sends one at a time, so this does not occur.

## Other limits

- `notes`: up to 32768 characters on the server (`StoreRequest.php`). The app sends the note as is.
- `currency_code`: must exist in the server's currency list. Otherwise the server returns 422.
- Rate limits: none stated in the spec. Self-hosted instances have no quota. The public demo site is not a target.
- Errors: 401 means the token is wrong or revoked. 422 means validation failed; the body names the field.
  Both are `HttpStatusException`, so they are "rejected", not retried as network errors.

## Ping

`GET /api/v1/about/user` (authenticated). Cheap check for the Home status, used in place of the catalog reads.
