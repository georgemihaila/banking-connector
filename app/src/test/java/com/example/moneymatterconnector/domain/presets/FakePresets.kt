package com.example.moneymatterconnector.domain.presets

import com.example.moneymatterconnector.data.TxType

/**
 * A preset that exists only in tests. It is not a real bank: the registry is empty on purpose, so these tests use
 * this one to exercise the checks and the import.
 */
val FakeBankPreset = BankPreset(
    packageName = "com.example.fakebank",
    displayName = "Fake Bank",
    country = "XX",
    rules = listOf(
        PresetRule(
            pattern = """Paid (?<amount>\d+[.,]\d{2}) (?<currency>[A-Z]{3}) at (?<merchant>[^.]+)""",
            type = TxType.EXPENSE,
            description = "Card payments",
            samples = listOf(PresetSample("Paid 44.00 RON at EXAMPLE SHOP.", "44.00", "RON", "EXAMPLE SHOP")),
        ),
        PresetRule(
            pattern = """Received (?<amount>\d{1,3}(?:[.,]\d{3})*[.,]\d{2}) (?<currency>[A-Z]{3})""",
            type = TxType.INCOME,
            description = "Incoming transfers",
            samples = listOf(PresetSample("Received 1,250.00 EUR", "1,250.00", "EUR")),
        ),
    ),
)
