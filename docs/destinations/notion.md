# Notion destination

Written 2026-12-04, Phase 7. Code: `app/src/main/java/com/example/moneymatterconnector/destination/notion/`.

Each transaction becomes one page in a Notion database. The app never edits or deletes pages.

## Versions used

- **`Notion-Version: 2026-12-01`**, sent on every request. It is the newest value the reference lists. The versioning
  page shows a template placeholder for "latest", so 2026-12-01 was taken from the request examples and the upgrade
  guide. The accepted values are `2026-03-11` and `2026-12-01`.
- In these versions the database object is a **data source**. The app searches for data sources, reads their
  properties, queries them, and sets `parent: { data_source_id }` when it creates a page.

## Sources

Fetched 2026-12-04 through a summarising fetch, not a verbatim copy. Check exact field names against the live
reference before changing the code.

- Versioning: https://developers.notion.com/reference/versioning (the "latest" text is an unfilled placeholder).
- Create a page: https://developers.notion.com/reference/post-page
- Retrieve a data source: https://developers.notion.com/reference/retrieve-a-data-source
- Query a data source: https://developers.notion.com/reference/query-a-data-source. The
  `/reference/post-data-source-query` URL returned 404.
- Search: https://developers.notion.com/reference/post-search
- Rate limits: https://developers.notion.com/reference/request-limits
- Upgrade guides: https://developers.notion.com/guides/get-started/upgrade-guide-2026-03-11 and
  https://developers.notion.com/guides/get-started/upgrade-guide-2026-12-01
- Fixtures in `app/src/test/.../destination/notion/` are trimmed from the shapes above. They are not copies of a live
  response. No Notion account or workspace was used.

## Auth

- An internal integration token, sent as `Authorization: Bearer <token>`. The user creates the integration at
  notion.so/my-integrations and shares the database with it (Connections on the database menu). Without the share,
  the search and every call return nothing or 404.
- Redirects are not followed, so the token never goes to an address other than the API root.

## Settings

| Field | Key | Kind | Required | Notes |
|---|---|---|---|---|
| Integration token | `token` | SECRET | yes | Stored as typed. |
| Database | `database` | REMOTE_CHOICE | yes | Options from `POST /v1/search` (data sources). The stored value is the data source id. |
| Title property (merchant) | `titleProperty` | REMOTE_CHOICE | yes | Title properties. The stored value is the property id. |
| Amount property | `amountProperty` | REMOTE_CHOICE | yes | Number properties. |
| Date property | `dateProperty` | REMOTE_CHOICE | yes | Date properties. |
| Reference property | `referenceProperty` | REMOTE_CHOICE | yes | Rich text properties. Holds the external id, for dedup. |
| Category property | `categoryProperty` | REMOTE_CHOICE | no | Select, status or rich text. |
| Account property | `accountProperty` | REMOTE_CHOICE | no | Select, status or rich text. |
| Accounts | `accounts` | LOCAL_LIST | no | Used when the account property is rich text or not set. |
| Categories | `categories` | LOCAL_LIST | no | Used when the category property is rich text or not set. |

Property choices are listed after Test connection, because the form loads them from the saved values. Property ids
are stored, not names, so renaming a property in Notion does not break the mapping.

The reference property is required because it is the only dedup key (see below). A database without one needs a
rich text property added before the destination can be set up.

## Endpoints used

Base `https://api.notion.com/v1`. Every request sends `Authorization`, `Notion-Version` and `Accept: application/json`.
A POST also sends `Content-Type: application/json`.

### 1. Data sources for the picker

`POST /v1/search`

```json
{ "filter": { "property": "object", "value": "data_source" }, "page_size": 100, "start_cursor": "<optional>" }
```

The filter value is `data_source`. `database` is not accepted in this version. Up to 5 pages are read. Each result
gives `id`, and its name is the plain text of its top-level `title` array.

### 2. Properties of the database (connect, send, and the property pickers)

`GET /v1/data_sources/{data_source_id}`

The properties are the top-level `properties` object, keyed by name. Each has `id`, `name`, `type`, and a type-specific
object. A select or status property lists its choices under `select.options` or `status.options`, each with `id` and
`name`.

### 3. Dedup lookup (send)

`POST /v1/data_sources/{data_source_id}/query`

```json
{
  "filter": { "property": "Reference", "rich_text": { "equals": "mmc-<installId>-<id>" } },
  "page_size": 1,
  "archive_status": "all"
}
```

The first result's `id` is returned as the remote id, and nothing is created. `archive_status: all` also finds archived
pages, so a page the user trashed is not created again.

### 4. Create the transaction page (send)

`POST /v1/pages`

```json
{
  "parent": { "data_source_id": "<id>" },
  "properties": {
    "Merchant": { "title": [ { "text": { "content": "Shop" } } ] },
    "Amount": { "number": -12.50 },
    "Date": { "date": { "start": "2026-11-20" } },
    "Reference": { "rich_text": [ { "text": { "content": "mmc-<installId>-42" } } ] },
    "Category": { "select": { "name": "Food" } },
    "Account": { "status": { "name": "Checking" } }
  }
}
```

Property keys are the names read in step 2, looked up from the stored ids on every send. The response `id` is the page
id, which is returned as the remote id.

### 5. Current user (Home status ping)

`GET /v1/users/me`

## Amount and sign convention

Notion has no sign convention of its own, so the app picks one. It matches the other destinations (YNAB, Actual):

- An expense is a **negative** number. A transfer leg is also negative, since it is an outflow.
- An income is a **positive** number.
- The amount is sent as a decimal in major units (two decimals), from the `OutgoingTransaction.amount` property.

The date is the day in the phone's time zone, as `yyyy-MM-dd`.

A user who wants absolute amounts plus a type column has to build that in the database (for example a formula).
That is not part of the app.

## Accounts and categories

- A select or status property lists its options. Each option name becomes an account or category, with the name as
  its id. The app writes the chosen value back by name: `{ "select": { "name": ... } }`.
- A rich text property has no options, so the local list is used.
- With no property mapped, the local list is used, and the value is not written to the page.
- Notion's behaviour when the name is not an existing option (for a select, whether it is created) is not verified
  here. Check it on a test database before relying on it.

## Rate limit

- The reference documents **180 requests per minute (an average of 3 per second)** on standard plans, and 600 per
  minute on Business and Enterprise. The app assumes the standard plan.
- A request over the limit returns HTTP 429 with the code `rate_limited`. The header `Retry-After` gives the wait in whole
  seconds. The body repeats it as `additional_data.retry_after`. A 529 is retried the same way.
- The app spaces every request at least **350 ms** apart, shared across all Notion calls in the process. It retries a 429
  or 529 up to 4 attempts in total, waiting for `Retry-After` (capped at 30 seconds, or 1 second when the header is
  missing).
- One send makes three calls: the schema, the dedup query and the create. At the spacing above, that is about one
  second per transaction. A queue of many transactions takes correspondingly longer.

## Dedup and idempotency

Notion has no idempotency key for page creation. The app uses **search before create**, on a property the user maps:

1. The external id `mmc-<installId>-<id>` is written to the reference property (rich text) on each page.
2. Before a create, the app queries the data source for that text. If a page exists (archived pages included), its id
   is returned and no page is created.
3. Otherwise the page is created.

A retry after a timeout therefore finds the first page and does not create a second. This assumes the query sees a
page written moments earlier. The docs do not state a consistency delay, so verify this on a live database. If the
user changes the reference property to another one, earlier pages are no longer found.

## Known limits

- The card's last four digits and the notification note are not stored. The app has no property role for them, so a
  user who wants them must add a role later.
- Only the first 5 pages of data sources (500) are listed in the picker.
- Property choices appear after Test connection, not on every form change.
- Text is cut to 2000 characters per rich text item, Notion's limit.
