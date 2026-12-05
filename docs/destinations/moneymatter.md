# MoneyMatter destination

Source: the app's own client, `app/src/main/java/com/example/bankingconnector/destination/moneymatter/MoneyMatterClient.kt`.
There is no public API spec for MoneyMatter. The endpoints are checked against its open-source backend, `letehaha/moneymatter` (`packages/backend/src/routes/transactions.route.ts`), and the calls the app makes are listed below. Written 2026-12-04, Phase 0a. The delete endpoint was added later, from that backend.

## Settings

Fields: `url` (server address, no trailing slash), `email`, `password`. All three are required.

## Auth

- `POST /api/v1/auth/sign-in/email` with JSON `{"email", "password"}`. The session comes back as a cookie, which the client keeps in memory.
- If a call returns 401, the client signs in once more and retries that call once.
- Every request sends `Origin: <url>` and `Accept: application/json`.

## Endpoints used

| Method and path | Used for | Notes |
|---|---|---|
| `GET /api/v1/accounts` | catalog, ping | Array of `{id, name, status, accountCategory, currencyCode}`. Archived, vehicle and asset accounts are left out of the catalog. |
| `GET /api/v1/categories` | catalog | Array of `{id, name, parentId}`. |
| `GET /api/v1/tags` | find the "Auto-imported" tag | Array of `{id, name}`, matched case-insensitively. |
| `POST /api/v1/tags` | create the tag if it is missing | Body `{name: "Auto-imported", color: "#6B7280"}`. Id is read from `response.id`, `data.id`, or `id`. |
| `POST /api/v1/transactions` | create one transaction | See below. The response id is read from `response.id` or `id`. |
| `DELETE /api/v1/transactions/{id}` | remote delete, from the Sent list | Moves the transaction to MoneyMatter's Trash. The app sends the id that the create call returned. Success is 200. |

Lists may be a bare array, or be under `response`, `data`, `items` or `results`.

## Create transaction body

- `accountId`: string, required by the app (a transaction without an account is never sent).
- `amount`: a JSON number in major units with two decimals, for example `12.50`. It is always positive.
- `currency`: ISO code, for example `RON`.
- `transactionType`: `expense` or `income`. A transfer is sent as two plain legs, each one of these.
- `time`: ISO-8601 instant from `occurredAt`.
- `note`: optional. Cut to 1000 characters, which is the server's limit.
- `transferNature`: always `not_transfer` (required by the server).
- `tagIds`: `[<auto-import tag id>]`.
- `location`: optional `{latitude, longitude}`.
- `categoryId`: optional.

## Amounts and signs

Amounts are positive. The type field carries the direction. Two decimals are assumed for every currency, as the app has always done.

## Foreign currency

MoneyMatter keeps each transaction in its account's currency. If a transaction's currency differs from the chosen account's:

1. The app reads the account's `currencyCode` from `GET /api/v1/accounts`.
2. It asks `GET /api/v1/currencies/rates/pair?from=<tx currency>&to=<account currency>&date=<YYYY-MM-DD>` for the rate on the transaction's date. The date is in the phone's time zone.
3. The sent `amount` is the transaction amount times that rate, rounded to two decimals, in the account's currency.
4. The bank's amount goes in `originalAmount`, with its code in `originalCurrencyCode`. MoneyMatter requires both or neither.

If MoneyMatter has no rate for the pair and date (404), the send fails with a message and is retried later, so nothing is recorded in the wrong currency. A currency the server does not report for the account is sent unchanged.

The path `/api/v1/currencies/rates/pair` comes from the backend's route mount (`setup-routes.ts`). The response field `data.rate` was read from the backend source, not from a live server, so check the figures against a real server before relying on them.

## Idempotency

MoneyMatter has no idempotency or external-id field in the calls above, so the app cannot ask the server to ignore a retry.
A retry after a timeout can create a duplicate. The app's own duplicate check (same amount, currency and time window) runs before queueing, which is the only guard.

## Rate limits

None documented. The app sends one transaction per request, one at a time, from the send queue.
