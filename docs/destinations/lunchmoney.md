# Lunch Money destination

Written 2026-12-04, Phase 5. Code: `app/src/main/java/com/example/moneymatterconnector/destination/lunchmoney/`.

## Version used

**v2** (`https://api.lunchmoney.dev/v2`). The developer docs say "New projects should use v2" and call v2 "the current
generation of the Lunch Money API". v1 (`https://api.lunchmoney.dev/v1`) is listed under "Legacy APIs". The docs give no
deprecation date for v1, so it is not used here.

## Sources

- Developer docs landing page: https://lunchmoney.dev redirects to https://developers.lunchmoney.app/. Fetched
  2026-12-04. Gives the version choice, the base URLs and the Bearer header.
- Introduction: https://developers.lunchmoney.app/introduction. Fetched 2026-12-04. Confirms v2 as current and the
  v2 base URL.
- Amounts and balances guide: https://developers.lunchmoney.app/amounts-and-balances. Fetched 2026-12-04. Sign rule
  (quoted below).
- Rate limits guide: https://developers.lunchmoney.app/rate-limits. Fetched 2026-12-04.
- OpenAPI spec: `lunch-money-api-v2.yaml` in the official npm package `@lunch-money/v2-api-spec`, version **2.11.2**
  (latest on npm at the time), read from https://unpkg.com/@lunch-money/v2-api-spec@2.11.2/lunch-money-api-v2.yaml.
  The spec's `openapi` is 3.0.2 and `info.version` is 2.11.2. It is about 498,000 characters, so it was read in
  100,000-character parts. The official TypeScript SDK repo (https://github.com/lunch-money/lunch-money-js-v2) names
  the npm package as its source of types but does not ship the YAML itself.
- The interactive reference at https://developers.lunchmoney.app/v2/docs did not give readable endpoint text when
  fetched, so the spec above is the source for paths and fields.
- Fixtures in `app/src/test/.../destination/lunchmoney/` are trimmed from the spec's field names and response
  wrappers. They are not copied verbatim, and no live account was used.

## Auth

- Access token, sent as `Authorization: Bearer <token>`. The spec's `bearerSecurity` scheme is `type: http`,
  `scheme: bearer`, `bearerFormat: JWT`. It is required on the live server.
- The user creates the token at https://my.lunchmoney.app/developers.
- A rejected token returns HTTP 401, which becomes `HttpStatusException`.
- The mock server (`https://mock.lunchmoney.dev/v2`) is not used by the app.

## Settings

| Field | Key | Kind | Required | Notes |
|---|---|---|---|---|
| Access token | `token` | SECRET | yes | Stored as typed. |

Base URL: `https://api.lunchmoney.dev/v2/`, fixed. Redirects are not followed.

Accounts and categories are remote catalogs, so no local list is needed.

## Endpoints used

Base `https://api.lunchmoney.dev/v2`. Every request sends `Accept: application/json` and the Bearer header.

### 1. Manual accounts (connect)

`GET /manual_accounts`

Response: `{ "manual_accounts": [ manualAccountObject ] }`. Fields of `manualAccountObject` (spec): `id` (int32), `name`
(1-45 chars), `display_name` (nullable), `type`, `subtype`, `balance`, `currency` (lowercase, 3 letters), `status`
(`active` or `closed`), `closed_on`, `external_id` (0-75 chars), and others.

Mapping: skip `status == "closed"`. `Account(id = "manual:<id>", name = display_name or name)`.
The `manual:` prefix is added by the app, so manual and Plaid ids cannot collide.

No query parameters and no pagination are declared on this endpoint in the spec.

### 2. Plaid accounts (connect)

`GET /plaid_accounts`

Response: `{ "plaid_accounts": [ plaidAccountObject ] }`. Fields used: `id` (int32), `name`, `display_name`
(nullable), `status`, `allow_transaction_modifications` (boolean).

The `insertTransactionObject` schema says a Plaid account "must have the 'Allow Modifications To Transactions'
property set (which is enabled by default)" before inserts into it are accepted.

Mapping: keep accounts where `allow_transaction_modifications == true` and `status == "active"`.
`Account(id = "plaid:<id>", name = display_name or name)`.

### 3. Categories (connect)

`GET /categories` (no `format` parameter sent, so the default nested form is used)

Response: `{ "categories": [ categoryObject ] }`. `categoryObject` fields: `id` (int32), `name`, `is_income`,
`is_group`, `group_id` (int32, nullable; the parent group, null when there is none or when it is a group itself),
`archived`, `children` (present on groups). The spec's `format` parameter takes `nested` (default) or `flattened`. The
flattened form was not read, so the code handles nested children recursively and does not depend on `flattened`.

Mapping: skip archived categories. Skip groups themselves (`is_group == true`), because the spec says `category_id`
"cannot be a category group". Children of a group keep the group id as `parentId`.
`Category(id, name, parentId = group_id or the enclosing group)`.

### 4. Insert transaction (send)

`POST /transactions`

Body (one transaction, since the app sends one per request; the spec allows 1 to 500):

```json
{
  "transactions": [
    {
      "date": "2026-12-04",
      "amount": "12.50",
      "currency": "ron",
      "manual_account_id": 12,
      "payee": "Shop",
      "category_id": 101,
      "notes": "Card payment at Shop",
      "external_id": "mmc-k3q9z2x7ab-42"
    }
  ]
}
```

- `date` (required): ISO 8601 `yyyy-MM-dd`, in the device's time zone.
- `amount` (required): a string matching `^-?\d+(\.\d{1,4})?$`. The app sends two decimals. Sign rule below.
- `currency`: lowercase ISO 4217, from the notification (`RON` becomes `ron`). Optional in the spec, defaults to the
  account's currency. Sent because the plan asks for it.
- `manual_account_id` or `plaid_account_id` (int32): exactly one, from the account id prefix.
- `payee`: sent when the merchant is not blank. The spec gives no length limit for it.
- `category_id` (int32): sent when set.
- `notes`: the notification text when not blank. The spec gives no length limit for it, so the app does not cut it.
- `external_id`: `OutgoingTransaction.externalId` (34 characters at most). The spec limit is 75.
- `apply_rules`, `skip_duplicates` and `skip_balance_update` are left out, so their defaults (`false`) apply.
  Rules on the account are not run, and the manual account's balance is updated.
- `status` is left out, so the default `unreviewed` applies.

Responses:

- `201`: `insertTransactionsResponseObject`, with `transactions` (array of inserted transactions; the first `id` is the
  remote id) and `skipped_duplicates` (array).
- A skipped item has `reason` (`duplicate_external_id` or `duplicate_payee_amount_date`),
  `request_transactions_index`, `existing_transaction_id` and `request_transaction`. For `duplicate_external_id`
  the send returns `existing_transaction_id` as the remote id, so a retry is not a second copy.
- `400`: `errorResponseObject` (`message`, `errors[].errMsg`). Becomes `HttpStatusException`.
- `401`, `429`, `500`: shared responses in the spec (`unauthorizedToken`, `rateLimited`, `serverError`).

## Amount and sign convention

Quoted from the amounts guide (https://developers.lunchmoney.app/amounts-and-balances): the API "uses standard
accounting convention (the bank ledger perspective)". Positive is "Money going out — debits, expenses". Negative is
"Money coming in — credits, income".

Quoted from the spec (`insertTransactionObject.amount`): "Positive values indicate a debit transaction, negative
values indicate a credit transaction."

This is the **reverse** of YNAB and Firefly in this app. The app therefore inverts the sign here:

- `EXPENSE` → positive (`12.50` for 1250 minor units). It is a debit.
- `TRANSFER` → positive (the outflow leg, sent as its own transaction, as in the other destinations).
- `INCOME` → negative (`-100.00` for 10000 minor units). It is a credit.

The account's `balance` has its own sign rule (its normal direction is positive); it is not sent.

The per-user `debits_as_negative` setting only changes how the Lunch Money app shows amounts. The guide says it "has
no effect on the API".

## Dedup / idempotency field

- `external_id` = `mmc-<install id>-<transaction id>` (`OutgoingTransaction.externalId`). The spec limit is 75.
- The spec says deduplication by `external_id` "will always occur regardless" of `skip_duplicates`. A repeat is
  reported in `skipped_duplicates` with `reason: duplicate_external_id` and `existing_transaction_id`.
- The `external_id` field description says creation "will fail if a transaction with this id already exists for the
  specified manual account". This is a second description of the same rule. It is not clear whether a repeat is a
  `201` with `skipped_duplicates` or a `400`. The code handles the `201` form, and a `400` becomes an error that the
  outbox shows. This is an open item below.
- No lookup is made before the POST, unlike Firefly. The retry relies on Lunch Money's own `external_id` check.

## Rate limit

- **100 requests per minute per IP address** (rate limits guide). The limit is per IP, not per token. Requests from
  one network share one quota.
- Over the limit: `429 Too Many Requests`, with `Retry-After` (seconds until the window resets) and
  `RateLimit-Remaining` / `RateLimit-Reset` on every response.
- Per-call cost: `connect` = 3 requests (manual accounts, Plaid accounts, categories). `ping` = 1 (`GET /me`). `send` =
  1 (one POST per transaction). The app caches the catalog in settings, so the pickers do not call Lunch Money.
- The guide gives no limit for payload size or batch size on `POST /transactions`, beyond the spec's 1 to 500
  transactions per request.

## Errors

- 400 carries `{ "message", "errors": [ { "errMsg" } ] }`. The app shows the status code and the first 200 characters of
  the body.

## Endpoints not used

`GET /me` is used only for `ping`. Balance, budget, tag, recurring, and split endpoints are not used.

## Open items

- **The external_id conflict response is not confirmed.** The spec describes both a `skipped_duplicates` entry and a
  failure for the same case. Live testing (the user's job) should check which one a retry produces. If it is a `400`,
  a retry after a timeout shows as an error, not as a duplicate.
- **Plaid `allow_transaction_modifications` wording is ambiguous.** The `plaidAccountObject` description says "If
  `false`, transactions imported for this synced account can have their properties ... be modified by the user". The
  insert rule says the property must be set for inserts. The app follows the insert rule: `true` means inserts are
  allowed. Not checked live.
- **Categories `format=flattened` was not read.** The app uses the default nested form and handles both shapes.
- **Currency.** The spec's `currencyEnum` is lowercase ISO 4217. A currency code the account does not use may be
  rejected by the API. Not tested live.
- **Category picker shows no group names.** The same gap as YNAB: `Category.parentId` is kept, but the picker does not show
  group names.
- **Requires an account.** The spec does not require `manual_account_id` or `plaid_account_id` on insert, but the app
  requires one, so an insert always names an account. This is a choice, not a limit of the API.
