# Backup and restore

A backup holds everything the app needs to run on a new phone: the monitored apps, the rules, the account and category
picks for each destination, the saved settings, and the destination credentials. It can also hold the history:
transactions, the send queue and captured notifications.

Backups are made from **Settings > Backup & restore**. A backup goes to a file the user chooses, or to the app's
folder in Google Drive.

## Daily backup

The backup screen can make a backup once a day, to a folder on the phone, to Google Drive, or to both. It runs
at about 3 a.m. through WorkManager.

- **Folder.** Choose a folder with the system picker. Each day a new encrypted file is written there, named
  `banking-connector-backup-auto-YYYYMMDD-HHmm.json`. The app never deletes files from the folder.
- **Drive.** Each day a copy is uploaded to the app's Drive folder, and the newest 7 daily copies are kept. Only
  names with the `auto-` part are deleted, so backups made by hand are never touched.
- **Password.** Daily backups need their own password, at least 8 characters, saved with **Save daily password**. It
  is kept in the app's encrypted preferences, so the job can run without the app open. This is a deliberate trade-off:
  anyone who can use the unlocked phone can read it. Changing it does not re-encrypt earlier files, so keep the old
  password for them.
- **History.** Daily backups include history by default. The switch is separate from the manual one.
- **Drive access.** Turning Drive on asks Google for access while the app is open. The daily job uses that access
  without a screen. If Google later asks again, the job stops and shows a notification asking the user to open the app.
- **Failures.** A failure is shown as a notification and in the screen under "Last daily backup". Network problems
  retry up to three times.

Daily settings are kept on the phone only. They are not part of a backup, so restoring a backup on another phone does
not turn daily backups on or change the saved password.

## What is in a backup

| Part | Contents |
| --- | --- |
| Apps | Monitored apps, their enabled flag, and the account each one posts to, per destination |
| Rules | Parse rules (pattern, type, source, trusted, enabled, hit count) and each rule's account, category and transfer account, per destination |
| Settings | Active destination, install id, Claude key and model, the Claude prompts, default currency, review mode, duplicate window |
| Destinations | Each destination's saved form values (credentials included), its cached accounts and categories, default account, and memo |
| History (optional) | Transactions, the send queue (outbox) and captured notifications |

Times of the last capture or connection are status, not settings, so they are not saved.

The **install id** is kept because each transaction sent to a destination has an external id built from it. Keeping the
id means a transaction re-sent after a restore has the same external id, so the destination can recognise it.

## File format

A backup is a JSON file. Two shapes exist, and both start with the same three fields.

Plain (no password):

```json
{
  "format": "moneymatter-connector-backup",
  "version": 1,
  "encrypted": false,
  "createdAt": 1764882900000,
  "contents": {
    "monitoredApps": [ { "packageName": "...", "label": "...", "enabled": true } ],
    "appTargets": [ ... ],
    "rules": [ ... ],
    "ruleTargets": [ ... ],
    "settings": { "activeDestination": "YNAB", "claudeKey": "...", "destinations": { "YNAB": { ... } } },
    "history": { "notifications": [ ... ], "transactions": [ ... ], "outbox": [ ... ] }
  }
}
```

`contents.history` is `null` when the backup was made without history.

Encrypted:

```json
{
  "format": "moneymatter-connector-backup",
  "version": 1,
  "encrypted": true,
  "kdf": "PBKDF2WithHmacSHA256",
  "iterations": 600000,
  "salt": "base64, 16 bytes",
  "iv": "base64, 12 bytes",
  "ciphertext": "base64, the plain document JSON encrypted, then the 16-byte tag"
}
```

The ciphertext decrypts to exactly the plain document above (with `"encrypted": false`). So an encrypted file and a plain
file differ only in the wrapper.

Field rules:

- Enums are stored by name (for example `"EXPENSE"`, `"YNAB"`, `"SENT"`).
- Times are milliseconds since 1970.
- A `null` setting means "never set". Restoring it removes the saved value, so the app default applies.
- Unknown keys are ignored when reading, so a file with extra fields from a later build still reads.

### Versions

`version` is the layout version (`BackupFormat.VERSION`, currently `1`). On restore:

- A file with a higher version is refused with "made by a newer version of the app". Nothing is read or replaced.
- A version below 1, or a damaged or unknown value (for example an enum name this build does not have), is refused as
  damaged. Every value is converted before anything is replaced, so a refused file changes nothing.

Bump `VERSION` only when an older app could not read the new layout. Adding an optional field does not need a bump.

## Encryption

Encryption is optional. The backup screen asks for a password when "Encrypt with a password" is on (the default). The
password must be at least 8 characters.

- The key is derived from the password with **PBKDF2-HMAC-SHA256** using a random 16-byte salt and **600,000
  iterations**, giving a 256-bit key.
- The document is encrypted with **AES-256-GCM** using a random 12-byte IV and a 128-bit tag.
- The header fields (`format`, `version`, `kdf`, `iterations`) are bound to the tag as additional data. Changing any of
  them makes the file fail to open.
- Only the JDK's standard algorithms are used (`SecretKeyFactory`, `Cipher`, `SecureRandom`). There are no extra crypto
  libraries.
- The password is never saved to disk and never sent anywhere. It stays in the screen's memory only while the backup or
  restore screen is open.

A wrong password and a changed file fail the same check, so the message says both: "Wrong password, or the backup was
changed after it was made."

**If the password is lost, the backup cannot be opened.** There is no recovery.

### Work factor

600,000 is the OWASP minimum for PBKDF2-HMAC-SHA256 and is the default in `BackupCrypto.ITERATIONS`. Each backup or
restore derives one key, so the cost is paid once per action. On a desktop JVM, deriving a key takes about 0.6 s; the
same measurement at 310,000 takes about 0.2 s. The on-device time was not measured for this change (no phone was
available while it was written). If a phone takes too long to be usable, lower `ITERATIONS` to at least 310,000 and
update this section. Files store their own iteration count, so older files keep working after a change.

Reading caps the iteration count at `MAX_ITERATIONS` (10,000,000), so a crafted file cannot make the app hang.

## Restore

1. Choose a file (from the phone) or a backup in Google Drive.
2. The app reads the file's header and checks the format and version. For an encrypted file it asks for the password.
3. The confirmation says what will be replaced. The user confirms, or cancels and nothing changes.
4. The app converts every value first. If any value is damaged, the restore stops before writing.
5. The settings are written in one commit.
6. The rules, apps, and history tables are replaced in one database transaction, keeping the ids so the links between
   rows still hold.
7. The app shows "Restore complete" and restarts, so every service and open screen loads the restored data.

Restoring replaces everything, not just what the file has:

- A backup **without history** clears the current transactions, send queue and captured notifications. Their ids are
  tied to the old rules, so they cannot be kept safely. The confirmation says so.
- Queued transactions in a backup with history are sent again on the next send run, as they would have been on the
  old phone.

The steps 5 and 6 are two writes. If the phone fails between them, the settings are new and the tables are old. Run the
restore again to finish it.

### Restore from a setup screen

`BackupScreen(onBack, onRestored, restoreOnly = true)` shows only the restore part. `onRestored` runs after the user
taps OK on "Restore complete". A setup wizard that offers "Restore from backup" on first launch can pass its own
callback (for example, to go to the home screen) instead of the restart that Settings uses. `restartApp(context)` is the
restart helper.

## Where files are saved

**File on the phone.** The default name is `banking-connector-backup-YYYYMMDD-HHmm.json`. The app uses the Storage
Access Framework, so the user picks the folder and the file is written there. Restore opens a file the same way.

**Google Drive.** The backup is stored in the app's own folder (`appDataFolder`) through the Drive REST v3 API. The
app talks to Drive with OkHttp and no Google client library. Calls to Drive do not follow redirects, so the token only
goes to Google. The list shows the date, size and name of each backup, newest first. Delete is permanent, and the screen
asks before it deletes.

### Why `drive.appdata` and not `drive.file`

The Drive section asks Google for `https://www.googleapis.com/auth/drive.appdata`:

- It limits the app to its own hidden folder. The rest of the user's Drive is not visible to it.
- The backup is not shown in the Drive app, so the user cannot open or delete it by mistake. Other apps cannot read it.
- `drive.file` would put each backup in the user's visible files. That also works, but the user then sees a file with
  their API keys in it, and it can be renamed, moved or edited.

Setting up Google sign-in is the same as for Google Sheets: the Android OAuth client in
`GOOGLE_OAUTH_CLIENT_ID` (see [docs/destinations/sheets.md](destinations/sheets.md#auth)). In the Google Cloud console,
add `https://www.googleapis.com/auth/drive.appdata` to the OAuth consent screen's scopes. Confirm on the consent screen
page that Google lists this scope as non-sensitive before you publish the app.

If `GOOGLE_OAUTH_CLIENT_ID` is not set in the build, the Drive section shows "Google sign-in is not set up in this
build" and its buttons are off. The file options still work.

## Unencrypted backups

A plain file holds the Claude key, the destination tokens, and any destination passwords in readable text. The screen
warns about this when encryption is off. Anyone with the file can use those credentials. Store plain backups somewhere
private, and prefer encryption for anything that leaves the phone.

## Code map

| File | Role |
| --- | --- |
| `backup/BackupFormat.kt` | Format name, version, file names, `BackupException` reasons |
| `backup/BackupDocument.kt` | The document (the JSON shape) |
| `backup/BackupMapping.kt` | Converts Room rows to and from the document |
| `backup/BackupCrypto.kt` | PBKDF2 and AES-GCM envelope |
| `backup/BackupCodec.kt` | Writes and reads plain or encrypted files; checks the version |
| `backup/BackupDao.kt` | Reads and replaces the backed-up tables |
| `backup/BackupManager.kt` | Export and restore orchestration |
| `backup/DailyBackup.kt` | Daily job: schedule, folder and Drive copies, keep-newest-7 rule |
| `backup/DriveBackupApi.kt`, `backup/DriveAuth.kt` | Drive REST calls and Google sign-in |
| `backup/AppRestart.kt` | Restarts the app after a restore |
| `ui/backup/BackupScreen.kt`, `BackupViewModel.kt` | The screen and its state |
| `data/Settings.kt` | `backupSettings()` and `restoreBackupSettings()` |
