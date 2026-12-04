# Banking connector

An Android app that turns your bank and payment-app notifications into transactions and sends them to the destination of your choice, automatically. Destinations: [MoneyMatter](https://github.com/letehaha/moneymatter), a webhook, a CSV file, Firefly III, YNAB, Lunch Money, Actual Budget, Notion and Google Sheets.

<table align="center">
  <tr>
    <td align="center"><img src="docs/screenshots/home.png" alt="Home" width="160"><br><sub>Home</sub></td>
    <td align="center"><img src="docs/screenshots/inbox.png" alt="Outbox" width="160"><br><sub>Outbox</sub></td>
    <td align="center"><img src="docs/screenshots/apps.png" alt="Apps" width="160"><br><sub>Apps</sub></td>
    <td align="center"><img src="docs/screenshots/rules.png" alt="Rules" width="160"><br><sub>Rules</sub></td>
    <td align="center"><img src="docs/screenshots/settings.png" alt="Settings" width="160"><br><sub>Settings</sub></td>
  </tr>
</table>

## How it works

1. **Capture** – a notification listener picks up notifications from the apps you choose.
2. **Parse** – regex rules extract the amount, currency, merchant, card and date. Claude can classify notifications and draft new rules for formats you haven't covered yet.
3. **Review** – anything uncertain lands in the **Outbox**, where you confirm, edit or dismiss it. Duplicates within a configurable window are skipped. The Outbox has three tabs: **To review**, **Queue** and **Sent**. Tap a sent item to see its record.
4. **Sync** – transactions are queued locally and sent to the active destination, retrying when offline. A queued transaction is always sent to the destination it was queued for, even if you switch later.

## Destinations

Only one destination is active at a time. The others keep their saved sign-in, so you can switch back from **Settings → Destination** without setting them up again. Rule accounts and categories, app accounts and the default account are stored per destination, so each one keeps its own choices.

| Destination | Connects with | Notes |
|---|---|---|
| MoneyMatter | Server URL, email and password | [docs](docs/destinations/moneymatter.md) |
| Webhook | Any URL that accepts JSON, optional signing secret | [docs](docs/destinations/webhook.md) |
| CSV file | A file you choose on the phone | [docs](docs/destinations/csv.md) |
| Firefly III | Server URL and personal access token | [docs](docs/destinations/firefly.md) |
| YNAB | Personal access token, then a budget | [docs](docs/destinations/ynab.md) |
| Lunch Money | Access token | [docs](docs/destinations/lunchmoney.md) |
| Actual Budget | actual-http-api wrapper, API key and budget Sync ID | [docs](docs/destinations/actual.md) |
| Notion | Integration token and a database | [docs](docs/destinations/notion.md) |
| Google Sheets | Google sign-in and a spreadsheet the app creates | [docs](docs/destinations/sheets.md) |

CSV, Webhook and Google Sheets have no remote account or category list, so you type those names in the app. Notion does the same unless its account or category property is a select or status property.

## Features

- Per-app rules, grouped by app, with floating search and a simulator to test them against sample notification text
- Default rule presets for bank apps: the Apps screen can import a bank's rules in one step. No presets ship yet, so this needs contributed presets (see [Contributing](#contributing))
- Claude-assisted classification and rule drafting, with editable prompts and a model picker (bring your own API key)
- Destination icons on Home and in the destination list, so you can see where transactions are going
- App lock: off, fingerprint with a PIN as backup, or PIN only. The app locks again after a grace period of immediately, 30 seconds, 1 minute or 5 minutes in the background
- Backup and restore to a file on the phone or to the app's own folder in Google Drive, optionally encrypted. Encrypted backups use AES-256-GCM, with the key derived from your password by PBKDF2-HMAC-SHA256 (600,000 rounds, random salt). See [docs/backup.md](docs/backup.md)
- First-run setup wizard: welcome (with **Restore from backup**), destination, permissions (notification access is required), apps (with default-rule import where a preset exists), optional Claude key, optional app lock, then done. Run it again from **Settings → Tools → Run setup again**. Installs that already have data skip it on upgrade
- Optional location tagging for transactions
- A notification for each processed notification: recorded, waiting for approval, skipped, or failed (including sends that fail)
- Foreground keep-alive service so capture survives battery optimisation
- Local storage with Room; Jetpack Compose UI
- **Settings → About** links to the project on GitHub

## Setup

The setup wizard opens on first launch and walks through steps 2 to 4 below. You can also do them later from Settings.

1. Build and install with Android Studio or `./gradlew installDebug` (requires a device or emulator on the project's `minSdk`).
2. In **Settings → Destination**, choose a destination, enter its details and tap **Test connection**. Setup notes for some destinations are below.
3. Grant notification access, notification and location permissions, and exempt the app from battery optimisation when prompted.
4. Pick the apps to watch and add rules, or let Claude draft them from the Outbox.

### Actual Budget (actual-http-api)

The app does not talk to Actual directly. It talks to the community [actual-http-api](https://github.com/jhonderson/actual-http-api) wrapper, which you run yourself next to your Actual server.

1. Start the wrapper following its README. Set `API_KEY` to a key you choose, and run it with `NODE_ENV=production`. The wrapper checks the key only in production mode. The Docker image sets this for you; a plain Node start may not, so set it yourself.
2. In the app, enter the wrapper address (for example `http://192.168.1.20:5007`), the same API key, and the budget **Sync ID** (in Actual: **Settings → Show advanced settings → Sync ID**). If the budget is end-to-end encrypted, also enter its encryption password.

### Google Sheets and Drive backup (Google sign-in)

Google sign-in needs an Android OAuth client that belongs to your own Google Cloud project. Create it once:

1. In [Google Cloud Console](https://console.cloud.google.com), create a project and set up the OAuth consent screen. Add these scopes to it:
   - `https://www.googleapis.com/auth/drive.file` for Google Sheets
   - `https://www.googleapis.com/auth/drive.appdata` for the Google Drive backup. Google Drive backup uses the same OAuth client and consent screen as Sheets.
2. Create an OAuth client ID of type **Android** with package name `com.example.moneymatterconnector` and the SHA-1 of the signing certificate you build with. For a debug build, run `./gradlew signingReport` and copy the SHA-1 of the `debug` variant. A release build needs its own SHA-1 (or Play's app signing SHA-1).
3. Add the client ID to `~/.gradle/gradle.properties`:

   ```properties
   GOOGLE_OAUTH_CLIENT_ID=<your client id>.apps.googleusercontent.com
   ```

4. Rebuild the app. Without this property the settings screen says sign-in is not set up, and the Drive backup buttons are off. File backups still work.

### Notion database

1. Create an internal integration at [notion.so/my-integrations](https://www.notion.so/my-integrations) and copy its token.
2. Share your database with the integration (database menu → **Connections**).
3. Add these properties to the database:
   - a **title** property for the merchant
   - a **number** property for the amount
   - a **date** property
   - a **rich text** property named **Reference**. The app writes each transaction's id there so a retry does not create a second page. Choose it as the Reference property in the app.
   - optionally, a select, status or rich text property each for the category and the account
4. In the app, paste the token, pick the database and map the properties.

## Download

GitHub Actions builds the APK on every push to `main`. Each build is attached to a GitHub Release tagged `build-<n>`, so you can download it from the repository's **Releases** page. Builds are signed with the release key when the signing secrets are set, and are debug builds otherwise. See [docs/ci.md](docs/ci.md) for the build pipeline and signing setup.

Development happens on `develop`. Several features are merged into `main` together when they are ready.

## Contributing

- Open pull requests against **`develop`**, not `main`.
- Before opening a pull request, run `./gradlew :app:testDebugUnitTest :app:assembleDebug`.
- Pull requests that add default rules for a bank app are welcome. The steps are in [docs/contributing-presets.md](docs/contributing-presets.md). Only add a bank whose notifications you have actually read, and remove personal data from the samples first.

## Known limitations

- **Not tested against live services.** Every destination is tested only against mock servers, using fixtures based on the public API docs. Send one real transaction to each destination you use before relying on it.
- **MoneyMatter can duplicate on retry.** MoneyMatter has no idempotency key, so a send that times out and is retried can create a second transaction.
- **Possible duplicate after upgrade.** A row that timed out before the per-install idempotency key was added can be imported twice if it is retried after the upgrade.
- **Open: CSV formula injection.** A merchant or note that starts with `=` can run as a formula when the CSV file is opened in a spreadsheet application. Not fixed yet. Google Sheets writes values as text, so a leading `=` should not be evaluated there (not yet confirmed on a live sheet).

## License

See [LICENSE](LICENSE).
