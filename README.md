# Moneymatter.Connector

An Android app that turns your bank and payment-app notifications into transactions in your MoneyMatter budget tracker, automatically.

## How it works

1. **Capture** – a notification listener picks up notifications from the apps you choose.
2. **Parse** – regex rules extract the amount, currency, merchant, card and date. Claude can classify notifications and draft new rules for formats you haven't covered yet.
3. **Review** – anything uncertain lands in an inbox where you confirm, edit or dismiss it. Duplicates within a configurable window are skipped.
4. **Sync** – transactions are queued locally and sent to your MoneyMatter server (accounts and categories are pulled from it), retrying when offline.

## Features

- Per-app rules with a simulator to test them against sample notification text
- Claude-assisted classification and rule drafting, with editable prompts and a model picker (bring your own API key)
- Optional location tagging for transactions
- Foreground keep-alive service so capture survives battery optimisation
- Local storage with Room; Jetpack Compose UI

## Setup

1. Build and install with Android Studio or `./gradlew installDebug` (requires a device or emulator on the project's `minSdk`).
2. In **Settings**, enter your MoneyMatter server URL and credentials, and optionally a Claude API key.
3. Grant notification access, notification and location permissions, and exempt the app from battery optimisation when prompted.
4. Pick the apps to watch and add rules, or let Claude draft them from the inbox.

## License

See [LICENSE](LICENSE).
