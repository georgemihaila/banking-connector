# Moneymatter.Connector

An Android app that turns your bank and payment-app notifications into transactions in your [MoneyMatter](https://github.com/letehaha/moneymatter) budget tracker, automatically.

<table align="center">
  <tr>
    <td align="center"><img src="docs/screenshots/home.png" alt="Home" width="160"><br><sub>Home</sub></td>
    <td align="center"><img src="docs/screenshots/inbox.png" alt="Inbox" width="160"><br><sub>Inbox</sub></td>
    <td align="center"><img src="docs/screenshots/apps.png" alt="Apps" width="160"><br><sub>Apps</sub></td>
    <td align="center"><img src="docs/screenshots/rules.png" alt="Rules" width="160"><br><sub>Rules</sub></td>
    <td align="center"><img src="docs/screenshots/settings.png" alt="Settings" width="160"><br><sub>Settings</sub></td>
  </tr>
</table>

## How it works

1. **Capture** – a notification listener picks up notifications from the apps you choose.
2. **Parse** – regex rules extract the amount, currency, merchant, card and date. Claude can classify notifications and draft new rules for formats you haven't covered yet.
3. **Review** – anything uncertain lands in an inbox where you confirm, edit or dismiss it. Duplicates within a configurable window are skipped.
4. **Sync** – transactions are queued locally and sent to your MoneyMatter server (accounts and categories are pulled from it), retrying when offline.

## Features

- Per-app rules with a simulator to test them against sample notification text
- Claude-assisted classification and rule drafting, with editable prompts and a model picker (bring your own API key)
- Optional location tagging for transactions
- A notification for each processed notification: recorded, waiting for approval, skipped, or failed (including sends to MoneyMatter that fail)
- Foreground keep-alive service so capture survives battery optimisation
- Local storage with Room; Jetpack Compose UI

## Setup

1. Build and install with Android Studio or `./gradlew installDebug` (requires a device or emulator on the project's `minSdk`).
2. In **Settings**, enter your MoneyMatter server URL and credentials, and optionally a Claude API key.
3. Grant notification access, notification and location permissions, and exempt the app from battery optimisation when prompted.
4. Pick the apps to watch and add rules, or let Claude draft them from the inbox.

## License

See [LICENSE](LICENSE).
