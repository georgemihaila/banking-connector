# CSV file destination

Sources: RFC 4180, "Common Format and MIME Type for Comma-Separated Values (CSV) Files", https://www.rfc-editor.org/rfc/rfc4180.
Android: the Storage Access Framework (`ACTION_CREATE_DOCUMENT`, `ContentResolver.takePersistableUriPermission`).
Neither was fetched in this phase (no network); the notes below follow the RFC text and the platform behaviour as known.
Written 2026-12-04, Phase 2. Code: `app/src/main/java/com/example/moneymatterconnector/destination/csv/`.

## Settings

| Field | Key | Required | Notes |
|---|---|---|---|
| CSV file | `file` | yes | Chosen with the file picker ("Choose file"). Stored as a content URI. Not drawn as a text box. |
| Accounts | `accounts` | no | One name per line. Each name is both the id and the name. Duplicates are dropped. |
| Categories | `categories` | no | Same as accounts. |

The file picker proposes `transactions.csv` and asks the system to create or choose a document. The app takes a
persistable read and write permission on it, so access survives restarts. Choosing another file releases the old
permission. Remove credentials does not release it.

## Writing

- Each transaction is one row, appended at the end of the file. Lines end with CRLF (RFC 4180).
- An empty file gets the header line first. A non-empty file is assumed to be ours and is not checked for a header.
- If the file does not end with a line break, one is added before the new row.
- The file is read in full before each write, so each send costs time proportional to the file size.
- Encoding: UTF-8, without a byte order mark.

### Columns

| # | Column | Value |
|---|---|---|
| 1 | `external_id` | `mmc-<install id>-<id>`. Stable for one transaction; see Idempotency. |
| 2 | `date` | Local date, `yyyy-MM-dd`, from the device time zone when the row is written. |
| 3 | `time` | Local time, `HH:mm:ss`. |
| 4 | `type` | `EXPENSE`, `INCOME` or `TRANSFER`. |
| 5 | `amount` | Signed, two decimals, e.g. `-12.50`. See Sign. |
| 6 | `currency` | Currency code, e.g. `RON`. |
| 7 | `merchant` | Merchant name, or empty. |
| 8 | `card_last4` | Last four card digits, or empty. |
| 9 | `account` | The account name the user chose, or empty. |
| 10 | `category` | The category name the user chose, or empty. |
| 11 | `note` | The original notification text, or empty. No length limit. |
| 12 | `latitude` | Degrees, when the phone recorded a location, else empty. |
| 13 | `longitude` | Degrees, when the phone recorded a location, else empty. |

### Sign

The amount column is signed, unlike the webhook payload. Income is positive. Expenses and transfer legs are negative,
which matches how the MoneyMatter destination treats a transfer leg (it sends it as an expense). The `type` column
says which kind the row is. A transfer leg is written as its own row, as in every destination.

## Escaping (RFC 4180)

A field that contains a comma, a double quote, a CR or an LF is wrapped in double quotes, and each double quote inside
it is doubled. Other fields are written as they are. Nothing else is escaped.

Spreadsheet applications may read a value that starts with `=`, `+`, `-` or `@` as a formula. Such values are written
unchanged, to keep the file exact RFC 4180.

## Idempotency

The `external_id` column is the dedup key. Before writing, the app scans the external id column of the file. If the
id is already there, nothing is written and the send counts as done. A retry after a failure therefore does not add a
second row. The file has no server-side ids, so the send returns no remote id.

## Connection and status

- Test connection checks that the file is still shared with the app, and returns the typed lists. It writes nothing.
- The Home status check (`ping`) does the same check.
- When access is lost, the check fails with "The CSV file is no longer shared with the app. Choose the file again in
  the settings." Queued rows stay queued and are retried after the file is chosen again.

## Not included

- No network is used.
- No accounts or categories are read from the file.
- Transfers are not joined into one row. Each leg is a row.
- A byte order mark is not written, so Windows Excel may need the UTF-8 encoding chosen on import.
