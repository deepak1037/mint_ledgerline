# Ledgerline

A personal budgeting app for Android, built to replace what Mint did: every account in one place, transactions that sort
themselves, budgets that warn you, bills that remind you, and a clear view of your net worth.

Your data lives only on your phone, in an encrypted database. Bank connections go through Plaid and a tiny server you run,
so neither the app nor anyone else ever sees your bank password.

## What it does

| Area | Features |
| --- | --- |
| Overview | Net worth with 12-month chart, this month's spending against last month and your budget, top alerts, budgets, upcoming bills, accounts, recent transactions, goals |
| Accounts | Link banks, cards, loans and brokerages through Plaid; sandbox bank to try linking; manual accounts for cash, a house or a car; card limit use; hide accounts; refresh on demand and twice a day in the background |
| Transactions | Automatic categories from 120+ built-in merchant rules; search; filter by account, category, month or "needs a category"; edit name, category, date, amount, tags and notes; split across categories; exclude from budgets; add cash transactions; export to CSV; pending charges that settle |
| Rules and categories | "Always use this category" from any transaction, with the option to fix past ones; rules with rename and amount limits; edit or delete built-in rules; re-run rules; your own subcategories |
| Budgets | Monthly budgets for any category, parent category, or "everything else"; rollover; progress bars with a pace marker; suggested amounts from your 3-month average; unbudgeted spending; past months |
| Bills | Monthly, weekly, quarterly and yearly bills; credit card bills that follow the card balance; paid detection from transactions; autopay; mark paid; reminders a set number of days before; recurring charges found for you |
| Trends | Spending by category with drill-down, spending over time with average, income vs spending with savings rate, net worth, top merchants; six time ranges |
| Goals | Save-up and pay-off goals, linked to an account or updated by hand, with the monthly amount needed to finish on time |
| Alerts | Over or near budget, bills due or unpaid, large purchases, fees, low balance, high card use, unusual spending, goals reached; as notifications and in an alerts list |
| Credit score | Track your score over time on a 300–850 dial (entered by hand) |
| Import | CSV, OFX and QFX statements with column mapping, sign detection and duplicate skipping |
| Security and backup | Encrypted database (SQLCipher, key in the Android Keystore); fingerprint/face/PIN lock; password-encrypted backup file you can save to Google Drive and restore; excluded from Android cloud backup |

The app opens with sample data so you can see everything working. Remove it in Settings → Your data.

## Project layout

- `core/` Pure Kotlin money logic (rules, budgets, bills, alerts, trends, import, backup, Plaid merge) with unit tests
- `app/` The Android app (Kotlin, Jetpack Compose, Material 3)
- `server/` The small Plaid token server (Node.js)
- `.github/workflows/build.yml` Builds the APK and publishes it as a GitHub release

See [SETUP.md](SETUP.md) to install the app and connect real banks.
