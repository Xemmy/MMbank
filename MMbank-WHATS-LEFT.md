# MMbank — what is left (after 0.159.2, 19 Dec 2026)

Sources: Part J of `MMbank-IMPROVEMENT-PLAN.md`, the working notes in `CLAUDE.md`, and the "Not covered by CI" lists in `MMbank-FEATURE-LOG.md`.

## 1. In flight

- Nothing. 0.159.2 (commit `de00ec0`, Hide balances masks the whole Budgets screen) is green: CI run 50500968183, dev APK published.

## 2. Small known gaps

| Item | Detail |
|---|---|
| "Edit categories" ignores Hide balances | `CategoriesScreen` shows its amounts, the "carried over" text, the bars' fill and the "Not counted toward caps" notice. The Insights budget card has the same gap. Fix shape is the same as J6 (pass `hidden` to `MoneyText`, empty bars, drop the over/near colour). Started and cancelled at your request, nothing is changed. |
| `MonthlyClose.billsOpen` | A late payment of last month's bill made this month counts as "paid in the month", which hides this month's own unpaid bill. Same shape as the loan fix I27. |

## 3. Larger items, not taken up

- Scheduled automatic backups (#67): needs a chosen folder (SAF) and a backup-key policy.
- SMS inbox import at onboarding (#11): needs READ_SMS and a privacy decision.
- Move from the legacy SQLCipher artifact to `net.zetetic:sqlcipher-android` (16 KB page-size devices).
- Move UI text into string resources, then an Arabic translation and an RTL pass.

## 4. Subscriptions, bills and Pay Later: not done

- "Split into 2" for a twins row.
- Per-account FX tolerance.
- Scan after a bulk SMS import.
- Pay Later editor switch for `sourceIsInstallment`.
- "Matched to …" line in the transaction detail sheet.
- To verify with real SMS: that du's receipt SMS parses to a merchant `BillDetector` recognises.

## 5. Device checks CI cannot do

CI proves logic and that the APK builds. It does not show rendering, navigation, notifications or permissions. Check these on the dev APK:

- **0.159.2**: the masked Budgets screen, the switch updating it live, the empty bars, TalkBack skipping the bars, the hint button filling the field.
- **0.159.1**: tapping the Uncategorized share and the "Category: Uncategorized" chip; Copilot's "See transactions"; clearing the chip; that Activity's list adds up to the Spending page figure.
- **0.159.0**: the "No category" line on Budgets (placement, tap to the Uncategorized queue, masking) and the Labels caption.

Dev APK: https://github.com/xemmy/mmbank/releases/download/dev-claude-mmbank-local-ai-parsing-4cfi14/MMbank-dev.apk

## 6. Not planned

Everything from the pasted v37→v40 proposal (migration drafts, PeriodWindow spec, Part F checklists, ISO-week handling) was already shipped in 0.109–0.121 or does not apply.
