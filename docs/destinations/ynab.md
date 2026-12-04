# YNAB destination

Written 2026-12-04, Phase 4. Code: `app/src/main/java/com/example/moneymatterconnector/destination/ynab/`.

## Sources

- YNAB API developer page: https://api.ynab.com. Fetched 2026-12-04. It gives the base URL, the Bearer header,
  the rate limit and the milliunit rule. HTTP 200, no 403 this time, so no fallback was needed.
- OpenAPI spec: https://api.ynab.com/papi/open_api_spec.yaml. Fetched 2026-12-04 (HTTP 200, not the GitHub copy).
  `openapi` 3.1.1, `info.version` 1.95.0. The file is about 140,000 characters, so it was read in two parts. The
  endpoint responses (201, 400, 409) were read from the first part. The transaction schema and the
  `SaveTransactionsResponse` fields were read from the second part.
- The spec's endpoint and parameter names differ from the plan's wording. Budgets are called **plans** in the
  current spec, so the paths below use `/plans`, not `/budgets`. The old `/budgets` path was not checked, so it
  is not used.
- Fixtures in `app/src/test/.../destination/ynab/` are hand-trimmed from the spec's field names and types. They are
  not copied verbatim, and no live account was used.

## Auth

- Personal access token, sent as `Authorization: Bearer <token>`. The user creates it under Account Settings, then
  Developer Settings.
- The spec's `bearer` scheme is `type: http, scheme: bearer`. No OAuth is used.
- A rejected token returns HTTP 401, which becomes `HttpStatusException`.

## Settings

| Field | Key | Kind | Required | Notes |
|---|---|---|---|---|
| Personal access token | `token` | SECRET | yes | Stored as typed. |
| Budget | `budget` | REMOTE_CHOICE | yes | Options from `GET /plans`. The stored value is the plan id. |

Base URL: `https://api.ynab.com/v1`, fixed. The older `api.youneedabudget.com/v1` still works, but YNAB asks clients to
use the new one. Redirects are not followed.

## Endpoints used

Base `https://api.ynab.com/v1`. Every request sends `Accept: application/json` and the Bearer header.

### 1. List budgets (picker)

`GET /plans`

```json
{ "data": { "plans": [ { "id": "<uuid>", "name": "Household", "last_modified_on": "...", "first_month": "...", "last_month": "..." } ], "default_plan": null } }
```

Choice mapping: `Choice(id = plans[].id, label = plans[].name)`.

### 2. Accounts (connect)

`GET /plans/{plan_id}/accounts`

```json
{ "data": { "accounts": [ { "id": "<uuid>", "name": "Checking", "type": "checking", "on_budget": true,
  "closed": false, "deleted": false, "balance": 150000, "cleared_balance": 150000, "uncleared_balance": 0,
  "transfer_payee_id": "<uuid>" } ], "server_knowledge": 12 } }
```

Mapping: keep accounts with `closed == false` and `deleted == false`. `Account(id, name)`.

### 3. Categories (connect)

`GET /plans/{plan_id}/categories`

```json
{ "data": { "category_groups": [ { "id": "<uuid>", "name": "Everyday", "hidden": false, "deleted": false,
  "internal": false, "categories": [ { "id": "<uuid>", "category_group_id": "<uuid>", "name": "Groceries",
  "hidden": false, "deleted": false, "budgeted": 0, "activity": 0, "balance": 0 } ] } ], "server_knowledge": 13 } }
```

Mapping: flatten the groups. Skip groups that are `deleted`, `hidden` or `internal` (the internal group holds Ready to
Assign and credit card payments). Skip categories that are `deleted` or `hidden`.
`Category(id, name, parentId = category_group_id)`.

Note: the picker only nests a category under a parent it can find in the same list. Groups are not selectable, so
they are not added as entries. The categories therefore show at the top level, and the group name is not shown
yet. This is a known gap, see "Open items".

### 4. Create transaction (send)

`POST /plans/{plan_id}/transactions`

Body (one transaction; the spec says a body holds `transaction` or `transactions`, not both):

```json
{
  "transaction": {
    "account_id": "<uuid>",
    "date": "2026-12-04",
    "amount": -12500,
    "payee_name": "Shop",
    "category_id": "<uuid>",
    "memo": "Card payment at Shop",
    "import_id": "mmc-k3q9z2x7ab-42"
  }
}
```

- `account_id`, `date` and `amount` are required (the app always sends them). `amount` is an integer.
- `payee_name` is sent when the merchant is not blank, cut to 200 characters. Otherwise it is left out, and YNAB
  leaves the payee empty.
- `category_id` is sent when set.
- `memo` is the notification text, cut to 500 characters, and sent when not blank.
- `date` is the ISO date (`yyyy-MM-dd`) in the device's time zone. The spec rejects future dates.
- Transfer legs are separate transactions, sent the same as expenses (an outflow).
- `cleared` and `approved` are left out, so YNAB's defaults apply (uncleared, not approved). The user reviews
  imported items in YNAB.

Responses:

- `201`: `data.transaction_ids` (array of strings) holds the new id. Mapping: the first one is the remote id. When
  `data.duplicate_import_ids` contains our `import_id`, the transaction was already stored, so the send returns
  null, not an error.
- `409`: taken to mean the import id already exists on the account (see the import_id note below). Treated the same as
  a duplicate: null, not an error.
- `400`: `HttpStatusException`, "rejected".
- `401`: `HttpStatusException`.

## Amount and sign convention

- Amounts are **milliunits**: 1 unit of currency = 1000 milliunits. The app sends `amountMinor * 10`, since one cent
  is ten milliunits. A 12.50 expense is `-12500`.
- The spec describes the amount only as "The transaction amount in milliunits format". It does not state the sign
  rule. The sign follows the import_id example (`-294230` for -$294.23) and YNAB's convention: **outflows negative,
  inflows positive**.
- The app sets the sign from the type:
  - `EXPENSE` → negative.
  - `TRANSFER` → negative (the outflow leg). Each leg is sent as its own transaction, as in the other destinations.
  - `INCOME` → positive.
- The budget currency is used. YNAB has no per-transaction currency field, so the notification's currency is not
  sent. If the notification's currency differs from the budget's, the amount is still booked in the budget currency.
  This is not checked.

## Dedup / idempotency field

- `import_id` = `mmc-<install id>-<transaction id>` (`OutgoingTransaction.externalId`). 34 characters at most, under the spec's
  limit of 36.
- Spec behaviour (import_id description): the transaction is "considered 'imported'". A repeated import id on the same
  account is not created again. The server reports it as a 409, or, in the 201 body, as `duplicate_import_ids`.
  Both are treated as "already stored".
- The spec also says an imported transaction is matched to a user-entered transaction on the same account with the
  same amount and a date within ±10 days. YNAB may therefore merge the import into a manual entry that already
  exists. This is YNAB's behaviour, not something the app does.
- The 409 handling comes from the spec text. It has not been checked against a live budget.
- Unlike Firefly, there is no lookup before sending. The retry relies only on YNAB's own import-id check.

## Rate limit

- **200 requests per hour per access token**, rolling window. Over the limit: HTTP 429, which becomes
  `HttpStatusException`. The outbox then retries with backoff.
- Per-call cost: `connect` = 2 requests (accounts, categories). `ping` = 1 request (`GET /plans`). `send` = 1 request
  (a single POST per transaction). The app caches the catalog in settings, so the pickers do not call YNAB.
- The Home status check calls `ping`, so it uses the same budget as a send. Heavy use of Home can use up the hour.

## Errors

- 400 and 409 carry `{ "error": { "id", "name", "detail" } }`. The app shows the status code and the first 200
  characters of the body.

## Open items

- **Reinstall collision (fixed):** the local transaction id restarts when the app is reinstalled, so the import id
  now includes a random install id, made once per install. A new install cannot reuse an old import id. A row that
  timed out before the upgrade and is retried after it gets the new form, so if its first attempt had reached YNAB,
  that one transaction could be imported twice.
- **Group names are not shown in the category picker:** see the categories note above. Fixing it needs a group
  entry or a richer `Category` model, both shared changes.
- **Not verified live:** the 409 response, the sign convention for transfers, and the `transaction_ids` shape in a
  real 201 (all from the spec text).
