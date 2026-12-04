# Google Sheets destination

Written 2026-12-04, Phase 8. Code: `app/src/main/java/com/example/moneymatterconnector/destination/sheets/`.

## Sources

Fetched 2026-12-04:

- Sheets REST reference: https://developers.google.com/sheets/api/reference/rest
- `spreadsheets.values.append`: https://developers.google.com/sheets/api/reference/rest/v4/spreadsheets.values/append
- `ValueInputOption`: https://developers.google.com/sheets/api/reference/rest/v4/ValueInputOption
- `ValueRange`, `Spreadsheet` and `SheetProperties` schemas, and the endpoint list: the machine-readable discovery
  document https://sheets.googleapis.com/$discovery/rest?version=v4 (read in parts; the `Sheet` schema was not in the
  part read, so the `sheets[].properties.title` field of the create body is taken from `SheetProperties`)
- Quotas: https://developers.google.com/workspace/sheets/api/limits
- Cell limits: https://support.google.com/drive/answer/37603
- Android sign-in: https://developer.android.com/identity/authorization
  (the page gives the Gradle coordinate `com.google.android.gms:play-services-auth:22.0.0`, the `drive.file` example,
  and the Android OAuth client set-up steps)

Not fetched: https://developers.google.com/workspace/sheets/api/guides/authorize returned 404 during the fetch. The
`drive.file` scope is confirmed as accepted by `spreadsheets.create`, `spreadsheets.values.get` and
`spreadsheets.values.append` in the discovery document. Whether it is a non-restricted scope is not confirmed here.

## Auth

- Google sign-in through Play services `AuthorizationClient`, scope `https://www.googleapis.com/auth/drive.file` only.
- Requests carry `Authorization: Bearer <access token>`. No refresh token is stored in the app.
- Before each send, and in Test connection and the Home check, the app calls `authorize()` silently and uses the token it
  returns. If the result needs UI (`hasResolution()`), the send fails with `HttpStatusException` and the message
  "Google Sheets needs you to sign in again", so it is reported as Rejected with that hint.
- Sign-in UI runs only from the destination settings screen, through the custom section in `SheetsSignInSection`.
- The app is matched to the Android OAuth client by package name and signing certificate. No client ID is sent in the
  requests. The `GOOGLE_OAUTH_CLIENT_ID` Gradle property only controls whether the settings screen offers sign-in (see
  Set-up).

### Set-up (the user does this once)

1. In Google Cloud, create a project, complete the OAuth consent screen (app name, support email, privacy policy URL).
2. Create an **Android** OAuth client with package name `com.example.moneymatterconnector` and the SHA-1 of the signing
   certificate used for the build (for a debug build, the debug keystore SHA-1; for a release build, the Play app
   signing SHA-1 if Play signs the app).
3. Put the client ID into `~/.gradle/gradle.properties`: `GOOGLE_OAUTH_CLIENT_ID=<client id>`. Without it the build
   uses the placeholder `GOOGLE_OAUTH_UNSET`, and the settings screen says sign-in is not set up.

## Spreadsheet

Created by the app the first time the user signs in (`spreadsheets.create`). The spreadsheet ID is stored in the
destination config (hidden field `spreadsheet`) when the user saves. The spreadsheet has one tab, `Transactions`.
Signing in again with a spreadsheet already stored only refreshes the grant. To start again with a new spreadsheet,
use Remove credentials, then sign in.

## Endpoints

Base URL `https://sheets.googleapis.com/`. All calls are `application/json`, bearer auth.

| Use | Call | Notes |
|---|---|---|
| Check (Test connection, Home) | `GET /v4/spreadsheets/{id}?fields=spreadsheetId` | 200 with `{"spreadsheetId": "..."}`. A 404 or 403 means the file is not reachable with this grant. |
| Create | `POST /v4/spreadsheets` | Body: `{"properties":{"title":"Transactions"},"sheets":[{"properties":{"title":"Transactions"}}]}`. Response has `spreadsheetId`. |
| Read ids | `GET /v4/spreadsheets/{id}/values/Transactions!A:A` | Response `values` is a list of rows, each a list of one cell. `values` is missing when the tab is empty. |
| Append | `POST /v4/spreadsheets/{id}/values/Transactions!A:M:append?valueInputOption=RAW&insertDataOption=INSERT_ROWS` | Body: `{"majorDimension":"ROWS","values":[[...], ...]}`. Response has `spreadsheetId`, `tableRange` and `updates`. |

`valueInputOption=RAW` (see Formula safety) and `insertDataOption=INSERT_ROWS` (new rows go below the table) are
query parameters of the append call. `includeValuesInResponse` is not set.

## Writing

- An empty tab gets the header row and the transaction row in one append. A non-empty tab gets only the row.
- Columns (same as the CSV destination, A to M):

| # | Column | Value |
|---|---|---|
| A | `external_id` | `mmc-<install id>-<id>`. Stable for one transaction; see Dedup. |
| B | `date` | Local date `yyyy-MM-dd`, text. |
| C | `time` | Local time `HH:mm:ss`, text. |
| D | `type` | `EXPENSE`, `INCOME` or `TRANSFER`. |
| E | `amount` | JSON **number**, two decimals, signed. See Amounts. |
| F | `currency` | Currency code. |
| G | `merchant` | Merchant, or empty. |
| H | `card_last4` | Last four digits, or empty. |
| I | `account` | The account name the user chose, or empty. |
| J | `category` | The category name the user chose, or empty. |
| K | `note` | The notification text, cut to 50,000 characters. |
| L | `latitude` | Number, or empty. |
| M | `longitude` | Number, or empty. |

## Amounts

- The amount cell is a JSON number, so the sheet can sum it. Text cells are JSON strings.
- Income is positive. Expenses and transfer legs are negative. This matches the CSV destination. The user has not yet
  decided the sign convention for all destinations, so this may change for every destination together.
- Transfers are two rows, one per leg, as in every destination.

## Formula safety

- Values are written with `valueInputOption=RAW`. The `ValueInputOption` description says RAW values "will not be
  parsed and will be stored as-is". So a merchant or note that starts with `=` is stored as text, not evaluated.
- The `USER_ENTERED` option is not used, because it parses values as if typed in the UI.
- Not yet confirmed on a live spreadsheet. The device check in the plan should include a merchant starting with `=`.
- The CSV destination is unchanged. Its rows can still be read as formulas by a spreadsheet application (see
  `docs/destinations/csv.md`).

## Dedup

- Before appending, the app reads column A (`external_id`) and skips the send when the transaction's id is already there.
  A retry after a timeout therefore does not add a second row, as long as the first attempt was stored.
- The send returns null, because the sheet has no per-row ids to return.
- Limits:
  - The check is by value in the sheet. If the user edits, sorts or deletes the `external_id` column, a retry can add a
    duplicate.
  - The read and the append are two calls. Two sends at the same moment could both find the id missing. The outbox
    sends one at a time, so this only happens if two app processes write at once.
  - Rows written before any `external_id` values existed, or added by hand, are not matched.
  - The read returns the whole column, so it gets slower as the tab grows.

## Rate limits and size

- Quotas (per the limits page): 60 read and 60 write requests per minute per user per project, and 300 of each per
  project. A send uses two requests (read, append), so about 30 sends a minute per user.
- A 429 is a rejected send (`HttpStatusException`). The outbox retries with its backoff, so no transaction is lost.
- A request payload should stay under about 2 MB (the limits page recommendation).
- Cells: the spreadsheet limit is 20 million cells or 100 MB. The 50,000-character cell limit appears in the Drive help
  for converted Excel files. The notes are cut to that size as a precaution. This is not a documented limit for new
  spreadsheets.

## Errors

- A refused request (4xx, 5xx) is `HttpStatusException` with `Google Sheets HTTP <code>: <body>`.
- A grant that needs UI is `HttpStatusException` with the sign-in-again text.
- A failed Play services call is `HttpStatusException` with the Google status code.
- A network failure is an `IOException`. The outbox retries it.

## Not included

- No native transfers.
- No per-row ids are returned.
- Remove credentials does not revoke the Google grant. Revoke it in the Google account settings if needed.
- Account and category names are typed in the app (local lists). Nothing is read from the sheet.
