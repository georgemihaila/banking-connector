# Contributing bank presets

A preset is a set of default notification rules for one banking app. The Apps screen offers to import them, so a
user does not have to write regular expressions. Adding a bank is one new file and one line in the registry.

Nothing ships yet. The registry (`BankPresets.all`) starts empty, because no bank's patterns have been checked.
Please only add a bank whose notifications you have actually read, and whose samples you can show are real.

## 1. Find the package name

The package name is the Android application id of the bank's app, such as `com.example.bank`. Any of these work:

- In the app, open **Apps**. Installed apps list their package name under the app label.
- On a computer with the phone connected over USB: `adb shell pm list packages | grep -i bank`.
- The Play Store page URL contains it: `https://play.google.com/store/apps/details?id=com.example.bank`.

## 2. Write the rules

Create one file under `app/src/main/java/com/example/moneymatterconnector/domain/presets/banks/`, for example
`ExampleBank.kt`:

```kotlin
package com.example.moneymatterconnector.domain.presets.banks

import com.example.moneymatterconnector.data.TxType
import com.example.moneymatterconnector.domain.presets.BankPreset
import com.example.moneymatterconnector.domain.presets.PresetRule
import com.example.moneymatterconnector.domain.presets.PresetSample

val ExampleBankPreset = BankPreset(
    packageName = "com.example.bank",
    displayName = "Example Bank",
    country = "RO",
    maintainerNote = "Checked against app version 5.2 on Android 15.",
    rules = listOf(
        PresetRule(
            pattern = """Paid (?<amount>\d+[.,]\d{2}) (?<currency>[A-Z]{3}) at (?<merchant>[^.]+)""",
            type = TxType.EXPENSE,
            description = "Card payments",
            samples = listOf(
                PresetSample(
                    text = "Paid 44.00 RON at EXAMPLE SHOP.",
                    amount = "44.00",
                    currency = "RON",
                    merchant = "EXAMPLE SHOP",
                ),
            ),
        ),
    ),
)
```

Each rule is a Java regular expression. The app reads these named groups:

| Group | Needed | Meaning |
| --- | --- | --- |
| `amount` | yes | The amount, with `.` or `,` before the cents. Thousands separators are allowed. |
| `currency` | no | A three-letter code such as `RON`. If absent, the destination's default currency is used. |
| `merchant` | no | The payee name. |
| `card` | no | The last digits of the card. The last four are kept. |
| `date` | no | Read by the rule engine, but not used when a transaction is created yet. |

Every rule needs an `amount` group, or the tests fail. Keep patterns specific enough that they do not match one-time
codes or balance notices. Use `TxType.EXPENSE` for money going out and `TxType.INCOME` for money coming in.

## 3. Add samples

Each rule needs at least one `PresetSample`: a real notification text, with the values it should produce.

- **Remove personal data before you commit.** Replace names with `EXAMPLE` or a generic name, card digits with
  `1234`, account numbers, phone numbers, addresses and balances with placeholders. The pattern must still match
  the anonymised text, so keep its shape (spacing, currency code, punctuation).
- `amount` is the amount as the notification writes it, such as `"1,250.00"`. The test converts it the same way the
  app does.
- `currency` and `merchant` are checked only when you set them. Leave them `null` to skip the check.

## 4. Register the bank

Open `domain/presets/BankPresets.kt`, import your preset and add it to `all`:

```kotlin
import com.example.moneymatterconnector.domain.presets.banks.ExampleBankPreset

val all: List<BankPreset> = listOf(
    ExampleBankPreset,
)
```

That is the only edit outside the new bank file.

## 5. Run the tests

From the repository root:

```
export ANDROID_HOME=/path/to/Android/Sdk
./gradlew :app:testDebugUnitTest
```

`BankPresetsTest` checks every registered preset:

- each pattern compiles and has an `amount` group;
- every sample matches, and reads the expected amount, currency and merchant through the app's rule engine;
- no two presets share a package name;
- no preset repeats a pattern.

If a check fails, the message names the bank, the rule number and the sample number.

## 6. Open a pull request

Push a branch and open a pull request **against `develop`**. In the description, say which app version and Android
version you checked, and how you found the sample notifications. Do not include screenshots or notification text
that still contains personal data.
