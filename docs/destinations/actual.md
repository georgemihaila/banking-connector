# Actual Budget destination

Written 2026-12-04, Phase 6. Code: `app/src/main/java/com/example/moneymatterconnector/destination/actual/`.

Actual Budget has no public HTTP API. Its official API is the Node package `@actual-app/api`. This app talks to the
community wrapper **actual-http-api**, which the user runs next to their Actual server. The app never sees the Actual
server password or the budget file.

## Versions used

- actual-http-api **26.12.0** (`package.json` on `main`, pushed 2026-12-01). Its `@actual-app/api` dependency is `^26.12.0`.
- The Actual server and client are not pinned by this app. The wrapper pins its own.

## Sources

- Project README: https://github.com/jhonderson/actual-http-api. Fetched 2026-12-04. Covers the environment variables,
  Docker and Node startup, and the `x-api-key` header.
- Wrapper source on the default branch, read through the GitHub API on 2026-12-04:
  - `src/v1/routes/accounts.js`, `src/v1/routes/categories.js`, `src/v1/routes/transactions.js`
  - `src/v1/routes/import.js` (the budget import route, not used here)
  - `src/v1/middlewares/api-key-authorization.js`, `src/v1/middlewares/error-handler.js`
  - `src/v1/actual-client-provider.js`, `src/config/swagger.js`, `server.js`, `Dockerfile`
  - The endpoint JSDoc (swagger) is served at `/api-docs/` on the running wrapper.
- Actual Budget API page: https://actualbudget.org/docs/api/. Fetched 2026-12-04. Confirms that the API is a Node
  library, the Sync ID location, and the encryption password.
- Actual Budget source that the wrapper runs, on the default branch of `actualbudget/actual`, read on 2026-12-04:
  `packages/api/methods.ts`, `packages/loot-core/src/server/api.ts`,
  `packages/loot-core/src/server/accounts/sync.ts` (import normalization and reconciliation),
  `packages/loot-core/src/server/transactions/index.ts` (the import result).
- Fixtures in `app/src/test/.../destination/actual/` are trimmed from the swagger examples and the source types. They
  are not copies of a live response. No live budget was used.

## Auth

- The wrapper checks the header `x-api-key` against its `API_KEY`. The app sends the key the user set.
- The check runs only when `NODE_ENV=production`. The wrapper's `Dockerfile` sets that, but a non-Docker run may not.
  Tell the user to keep it set. The field hint does not mention this.
- An end-to-end encrypted budget also needs the header `budget-encryption-password`. The app sends it only when the
  user has set the field. A wrong password, or a missing one, comes back as an error from the wrapper.
- The header values are sent as HTTP headers, so they must be ASCII. The field hint says so for the encryption password.

## Settings

| Field | Key | Kind | Required | Notes |
|---|---|---|---|---|
| actual-http-api address | `url` | URL | yes | For example `http://192.168.1.20:5007`. Must start with `http://` or `https://`. Trailing slash removed. |
| API key | `apiKey` | SECRET | yes | The wrapper's `API_KEY`. |
| Budget sync ID | `budgetId` | TEXT | yes | Actual: Settings, Show advanced settings, Sync ID. Used in every path. |
| Budget encryption password | `encryptionPassword` | SECRET | no | Only for an end-to-end encrypted budget. |

The user runs actual-http-api themselves. The app does not host it and does not create accounts anywhere.

Base path: `<url>/v1`. Redirects are not followed, so the key never goes to an address the user did not enter.

## Endpoints used

Every request sends `Accept: application/json`, `x-api-key`, and `budget-encryption-password` when set.

### 1. Accounts (connect and ping)

`GET /v1/budgets/{budgetSyncId}/accounts`

Response: `{"data": [account]}`. Fields used: `id` (string), `name`, `closed` (boolean). `offbudget` is not used.
Mapping: drop `closed: true`. `Account(id = id, name = name)`.

`ping()` reads this same endpoint.

### 2. Category groups (connect)

`GET /v1/budgets/{budgetSyncId}/categorygroups`

Response: `{"data": [group]}`. Each group has `id`, `name`, `hidden`, and `categories` (an array of categories with `id`,
`name`, `hidden`, `is_income`, `group_id`).

Mapping: drop hidden groups and hidden categories. Each category becomes `Category(id, name, parentId = group.id)`, so the
group is the parent.

The plain `GET /categories` endpoint is not used, because it does not carry the group name for each category.

### 3. Add a transaction (send)

`POST /v1/budgets/{budgetSyncId}/accounts/{accountId}/transactions/import`

Request body:

```json
{
  "transactions": [
    {
      "date": "2026-12-04",
      "amount": -1250,
      "payee_name": "Shop",
      "category": "9fa2550c-c3ff-498b-8df6-e0fbe2a62e0e",
      "notes": "Card payment at Shop",
      "imported_id": "mmc-install001-42"
    }
  ],
  "payeeNameNormalization": "original"
}
```

- `account` is not sent in the body. The path's `accountId` sets it.
- `category` is left out when the transaction has none. `notes` is left out when there is no note.
- `payeeNameNormalization: "original"` keeps the merchant as written. The wrapper's default, `title-case`, changes it.
- `defaultCleared` is not sent, so the wrapper's default of `true` applies. Transactions arrive cleared.

Response: `{"data": {"added": [id], "updated": [id], "deleted": [...], "errors": [...]}}`. The app returns
`added[0]`, or `updated[0]` when nothing was added. Both are string ids.

Status: the route calls `res.json(...).status(201)`. The status call runs after the body is sent, so the wrapper answers
200 in practice. The app accepts any 2xx.

Why the import route, not `POST /v1/budgets/{id}/accounts/{accountId}/transactions`: the single-transaction route calls
`api/transactions-add`, which skips the reconciliation step and returns the string `'ok'`. It gives no id, and it does not
match `imported_id`, so a retry would create a second copy. The import route runs the reconciliation that matches
`imported_id`. This is a deliberate change from the plan's wording "POST a transaction to an account".

## Amount and sign

- Integer **cents**, with no decimal point. `-1250` is -12.50.
- The import path requires integers. `sync.ts` rejects a non-integer amount with `Amount is invalid, must be an integer`.
  The bank-sync path is the only one that converts decimals, and the app does not use it.
- **Expense: negative.** **Income: positive.** A transfer leg is an outflow, so it is negative. This matches the YNAB
  destination.
- The app's `OutgoingTransaction.amountMinor` is a magnitude. `actualAmount()` takes its absolute value and sets the sign
  from `TxType` alone.

## Dedup and idempotency

- The field is `imported_id`, set to `OutgoingTransaction.externalId`, which is `mmc-<installId>-<id>`.
- Reconciliation looks for an existing transaction with the same `imported_id` in the same account (`sync.ts`, the
  `imported_id = ? AND account = ?` query). A match is updated, not added, and comes back under `updated`.
- A retry after a timeout therefore does not create a second transaction. The retry returns the existing id.
- Limits: the match is per account. If a retry resolves to a different account, it is a new transaction. A transaction
  the user deleted in Actual is not reimported, because `reimportDeleted` defaults to false.

## Errors

- Non-2xx responses become `HttpStatusException` (the server refused). Unreachable wrapper: `IOException`.
- The wrapper's error handler sends:
  - 403 for a wrong API key, in production only
  - 404 for an unknown budget sync ID or account
  - 400 for a validation error
  - 500 for an unreachable Actual server, a wrong encryption password, or any other failure
- A 500 is therefore reported as a refusal, which is the response the wrapper gives.

## Rate limits

None documented by the wrapper or Actual. The wrapper runs on the user's network. Each request opens and syncs the
budget. The wrapper closes an idle client after `ACTUAL_CLIENT_IDLE_TIMEOUT_MINUTES` (default 60).

## Not verified live

No Actual server, wrapper or budget was contacted. Test fixtures come from the swagger examples and the source types.
Before release, the user should check a real transaction against their own wrapper, as the Phase 9 verification
describes.
