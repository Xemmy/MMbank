# MMbank
Android personal-finance app. Kotlin, Jetpack Compose, Room, MVVM.

## Environment — CRITICAL
- Verification happens ONLY via GitHub Actions
  (.github/workflows/test-build.yml) after pushing to the remote branch.
- Workflow: write code + pure-JVM unit tests -> push -> read CI results.

## What CI actually runs (.github/workflows/test-build.yml)
Triggered on push to `main` and `claude/**` (not for docs-only pushes: `paths-ignore: **/*.md`),
on pull requests to `main`, and by manual dispatch. Four jobs:

1. **lint-and-unit-tests** ("Unit Tests") — runs `./gradlew :app:testDebugUnitTest --no-daemon -x lint`.
   A failing (or non-compiling) test fails this job. On failure, the
   "Summarize failing tests" step lists each failing `Class.method: message`
   in the log and the run summary. Lint never runs (`-x lint` skips it).
   HTML reports and XML results are uploaded as the `unit-test-results` artifact.
2. **build-apk** — runs in parallel with the tests (no `needs`), so a red
   commit's APK can still be inspected. Runs `./gradlew :app:assembleDebug`
   (2 attempts: plain, then after `clean`), verifies `app-debug.apk` exists and
   uploads it as `MMbank-<versionName>-<versionCode>.apk` in the `mmbank-debug-apk`
   artifact (GitHub serves artifacts as a zip). There is no release build any more.
3. **publish** — only on a push when both jobs above succeeded. On `claude/**` it
   recreates the prerelease `dev-<branch with / as ->` with a direct `.apk`:
   `https://github.com/<owner>/<repo>/releases/download/dev-<slug>/MMbank-dev.apk`
   (the link is also at the top of the run summary). On `main` it publishes
   `v<versionName>` with `MMbank-v<versionName>.apk`, and skips with a warning if
   that tag already exists (version not bumped).
4. **final-status** — fails the workflow unless BOTH the unit tests and the
   APK build succeeded. Skipped when the run is cancelled: a newer push to
   the same ref cancels the running one (`cancel-in-progress`), so wait for a
   push's run to finish before pushing again, or its result is lost.

**Consequence: a green workflow means the unit tests passed AND the APK
built.** Beyond MigrationSqlTest (migration SQL on real SQLite via
sqlite-jdbc), it proves nothing about Compose rendering, navigation,
notifications, permissions or anything else needing the Android framework —
there is no instrumented/Robolectric suite — so list those under "Not covered
by CI" in the feature log.

## Conventions
- Room schema changes: bump `version` in data/local/AppDatabase.kt and add an
  explicit Migration object with raw SQL. Never use destructive migration.
- Domain models (domain/model/Models.kt) mirror entities
  (data/local/entity/Entities.kt) via toEntity()/toDomain() mappers.
  Any field added to one must be added to all three, with a mapper
  round-trip unit test.
- Every new piece of logic gets a pure-JVM unit test in the same commit.
- Bump the app version on every functional update: `versionCode`/`versionName`
  in app/build.gradle.kts. Increment `versionCode` by 1 each time; move
  `versionName` by patch for fixes (0.3.0 -> 0.3.1), minor for new features
  (0.3.1 -> 0.4.0). Do it in the same commit as the change. Pure test/docs/CI
  edits with no APK-behavior change don't need one.
- MMbank-PHASED-UPGRADE-PLAN.md (Phases 0-6) is complete — see
  MMbank-HANDOVER.md for that state. Further work proceeds directly per user
  request, not phase-gated; the conventions on this page still apply to it.
- Settings toggles come in two shapes, pick deliberately: a plain
  AppPreferences boolean re-read inside the one ViewModel's combine (e.g.
  hideZeroBalances) when only that ViewModel needs it; a reactive StateFlow
  on AppContainer (e.g. hideBalances) when multiple independent
  ViewModels/screens must reflect the change live.
- Improvement tracker: MMbank-IMPROVEMENT-PLAN.md — mark items ✅ (with version) in the same commit that delivers them.

## Working notes: Subscriptions & Bills (0.127 → 0.137, Nov 2026)
Where the work lives: `MMbank-SUBSCRIPTIONS-PLAN.md` (phases 1-8, all delivered), per-release entries at the end of `MMbank-FEATURE-LOG.md`.

**Workflow lessons**
- CI is the only verification. After a push, wait for the run to finish before pushing again (`cancel-in-progress` loses the result). A red run with "Plugin ... was not found" (KSP/Gradle) is infrastructure: re-run the failed jobs once the run has completed, don't change code.
- The user installs the dev APK from the direct link `https://github.com/xemmy/mmbank/releases/download/dev-claude-mmbank-local-ai-parsing-4cfi14/MMbank-dev.apk` (refreshed by every green push to `claude/**`) and reports from the in-app **`?` dialog** (Subscriptions → "Why isn't it detected?"). Detection quality is tuned from those screenshots, not guessed.
- No local Gradle: hand-reason test fixtures. Subscription/bill fixtures break easily on exact gaps (weekly/bi-weekly now need 4 charges and gaps within 1 day) and on merchant names that match the never-subscription patterns.
- A new Room column must also be added to `MigrationSqlTest.addedColumns` (stripped from the v25 baseline) and the schema file/version strings in that test bumped; new tables go in `addedTables`.

**Subscription model (do not undo)**
- Rows are keyed by id, not merchant; several rows per merchant (even identical twins) are fine. Links are `(transactionId, subscriptionId)`. A row with any link, or `isManual`, is user-owned: rescan recomputes it from its own charges and never deletes it. `SubscriptionRescan.plan` is pure; detection (`SubscriptionRadarEngine`, v3) sees only unlinked charges.
- Detection is deliberately conservative. Blocklist `domain/intelligence/NeverSubscription.kt` (rides, delivery, groceries, fuel, outings, restaurants, beauty, clinics, telecom/utility billers); user "Never" keys live in `AppPreferences.neverSubscriptionKeys` (NOT in backups). Two-charge "possible" needs the same day of month unless the SMS says subscription/renewal. Add merchant spellings to the pattern lists when the `?` dialog shows a miss.

**Bills (telecom/utilities)**
- du, e&/Etisalat, DEWA etc. are bills, not subscriptions: `BillDetector` buckets payments by calendar month (amount and day are free), `BillAutoMatch` marks a tracked bill paid from the captured SMS. Providers listed in `BillDetector.PROVIDERS`; "DU Google Payment" is intentionally NOT a biller.
- One payment can arrive as the bank deduction SMS **and** the provider receipt (which names the phone line). `CaptureDedupPolicy.isBillPair` merges them (24 h window), the line is kept in `transactions.billRef`; two number-less bank SMS stay two payments (the user's second line). `BillDuplicateFinder` + the Bills "Merge" card clean up old doubles.
- Line numbers (0.139.0): `BillDetector.accountRef` folds Arabic digits, prefers a UAE mobile, then a keyword-led number (contract/customer/billing/service account, "for/to account", "du/e& account", line/mobile/phone/msisdn, Arabic "رقم العقد/الهاتف..."), then a landline; bare "account" (the bank's own) is never read. Keep the bank's deduction SMS ref-less or bank + receipt stop pairing.
- Numbers in general (0.139.0): one amount integer pattern (`domain/parser/AmountPatterns.INTEGER`, Western + Indian grouping, max 9 plain digits) and one digit helper (`util/Digits`); use them in any new regex/comparison instead of `\d+` or `Char::isDigit`.
- What a built-in rule leaves blank (0.192.1) is filled by `BuiltInFill` from the amount's own sentence: the shop, the card or account ending, and a biller's own receipt ("received your payment" from a `BillDetector` sender) is a DEBIT to that biller, never income. A refund takes the shop after by/from/at. It never overwrites (except an Arabic "your card ... at SHOP" read whole as the shop) and never touches a user's rule; the same words from a bank stay a credit. Still to compare with the user's real du SMS.

**Other delivered pieces worth knowing**
- Quick "Split with Tabby ×X" (`PayLaterSplit`, `PayLaterPlan.sourceIsInstallment`, `PayLaterAutoMatch`); merchant rename everywhere with future aliases (`merchant_aliases`, Settings → Merchant renames); charge search (`ChargeFilter`); subscription totals/groups (`SubscriptionTotals`, `SubscriptionGroups`); Undo snackbar via `MMScaffold(snackbarHost)`.
- Tabby split-in-4 (0.142.0): the checkout SMS (`PAY_LATER_PURCHASE_RULE`, merchant = shop) + Tabby's receipt (`PAY_LATER_RECEIPT_RULE`, a DEBIT "Tabby", Tabby sender only) + the paying card's charge (ANY bank, recognised by "Tabby" via `PayLaterProviders.providerOf`). Receipt + charge merge at capture (`CaptureDedupPolicy.isPayLaterReceiptPair`). Plans are created only after the user reviews them (Activity banner → `TabbySplitDetector`/`TabbySplitPlan`, whole history). "Each payment when paid" = `sourceIsInstallment` + the purchase hidden from spending. Nothing from a reviewed split may be left "in no account" (`needsAccount`): the review's "Paid from" picker (`TabbySplitPlan.defaultPaidFrom`) files receipt-only payments, the purchase row is `historyOnly` (it must NOT go on a card), and `matchInstallment` files an account-less matched charge to the plan's card.
- A split is one purchase (0.143.0): every Pay Later payment takes the purchase's category and person (`PayLaterAttribution`, `AssignmentSource.PLAN`, which merchant learning never overwrites or learns from). Editing any row of a split re-files the whole split (`PayLaterRepository.refileSplitOf`). Never learn a merchant category rule from a row in a split or one that paid a provider ("Tabby" names the collector, not the purchase): `PayLaterAttribution.learnsMerchantRule`.
- One payment, one row (0.187.0, do not undo): `PayLaterAutoMatch.match` takes the first unpaid installment that fits amount and date, not only the first unpaid; `matchRecorded` lets the bank's SMS replace a row recorded with "Pay" (`PayLaterRepository.replaceRecordedPayment`). A typed row + its captured twin is only offered for merging (`CaptureDuplicateFinder.typedMatches`, always keeps the bank's row).
- Removing a subscription (0.187.0): `SubscriptionRescan.wouldComeBack` decides between delete and dismiss. Every total of subscriptions counts `SubscriptionTotals.running(...)` only; `probablyStopped` rows go under "Did this stop?".
- `UpcomingPayments.withoutBilled` drops a subscription already covered by a bill; every caller that plans payments must use it.

**Capture dedup (0.144.0, do not undo)**
- A channel is the SMS inbox or one notifying app package (`CaptureDedupPolicy.channelKey`), not just `TransactionSource`. A row takes one copy per channel; `transactions.captureCopies` remembers them. Compare message text only with `CaptureText.key`/`same` (never `trim()`/`==`).
- Late copies (mobile data off, no signal) match on the bank's printed time or balance (`CaptureAnchors`), up to 72 h; printed times are never compared with the phone clock. Different printed balances/times always mean two payments.
- Already-doubled rows are cleaned by the user from Activity (`CaptureDuplicateFinder`, `mergeCaptureDuplicate`); never auto-delete.

## Working notes: Colour & Motion (0.146 → 0.148, Dec 2026)
- Every animation reads `LocalMotion.current` / `MMTheme.motion` (`MotionSpec`, from Settings → Appearance → Motion: Full / Subtle / Off). Never read `ANIMATOR_DURATION_SCALE` elsewhere: only `MMbankTheme` does (`rememberSystemReduceMotion`), and it forces Off.
- Pure animation maths lives in `ui/motion/MotionMath.kt` (count-up, reveal, stagger, polyline, pop, squish) and `Confetti`; composables in `ui/motion/` only drive a 0..1 clock. Read animated values in draw / `graphicsLayer` lambdas, not in composition (count-up text is the one exception).
- Count-ups and chart reveals are off while balances are hidden; TalkBack reads only final figures (`clearAndSetSemantics`).
- Categorical chart colours go through `resolveSeriesColors` / `MMColors.seriesColors` (own colour nudged to 3:1, near-duplicates moved to a chart token, "Other" neutral). Colour maths: `ui/theme/ColorMath.kt`; tests can't call `categoryColor()` (Android), use `colorFromHexOrNull`.
- Lazy lists: wrap keyed items with `revealItem` (or `motionItem().revealIn(reveal, key)` on the item's root); the wrapper is a Column because an item with several roots stacks them.
- Celebrations: `LocalCelebration.current.celebrate()` (hosted in MainActivity); trigger only on a transition observed this visit, never on opening a screen.

## Working notes: Navigation (0.148.1)
- A bottom-bar / rail tap always ends on that tab's plain root: `TabRouting.planTabTap` (pure, tested) decides Stay / PopTo / ResetRoot / Fresh. Never reintroduce `saveState`/`restoreState` on tab switches (it restored child screens and made the bar look stuck), and route any new "jump to a tab" through `onTabClick`.
- Back arrows call `navController.goBack()` (pop, or Home when nothing is left); a new plain route must be owned in `TabRouting.ownerByBaseRoute` or listed as deliberately unowned in `AppNavigationTest.everyScreenIsOwnedByATabOrDeliberatelyNot`.

## Working notes: Money coach (0.149.0)
- Advice is deterministic rules on the user's numbers, pure in `domain/advice/` (`AdviceAssembler` joins the app's data into an `AdviceSnapshot`, `AdviceRules` / `AdviceEngine` judge it, `AdviceWording` words it with an injected money formatter). The app side only fetches data (`AppContainer.buildAdviceSnapshot`) and renders (`ui/screens/advice/`). Plan, research and thresholds: `MMbank-ADVICE-PLAN.md`; tracker Part H.
- One definition of every number: typical months are `MoneyBaselines` (median of complete months, via `LedgerMath`), "due before payday" is `CommittedOutflows.dueWithin` over `UpcomingPayments` (bills, subscriptions, card dues, Pay Later, loan instalments via `LoanSchedule`). Home's safe-to-spend and the advice read the same functions; don't reintroduce a second reserve calculation.
- Needs / wants: `categories.spendKind` (user's choice) wins, else `SpendKindResolver` by name. New advice cards need a stable key (`AdviceDismissals.cleanKey`), a tier, an `AdviceFacts` type with wording, an `AdviceAction` mapped in `AdviceRoutes`, and a test.
- The money profile and payday are container flows (`adviceProfile`, `paydayOfMonth`); a restore calls `reloadAdviceSettings()`. Dismissals are not in backups.
- Data health (0.156.0): one source, `AppContainer.buildDataHealth()` over pure `DataHealth` (real rows only; "to review" = `DataHealth.needsReview`, the Review screen's query). Monthly close: pure `MonthlyClose`; closed months are `AppPreferences.closedMonths` / `container.closedMonths` ("2026-11"), not in backups. Every new `AdviceAction` needs a label in `AdviceWording.actionLabel` and a route in `AdviceRoutes` (both tested).
- Nudges (0.157.0): all opt-in (Settings → Notifications), off by default, and their switches and "last sent" days are not in backups. Big spending day = pure `SpendAlert` (today > 2× the daily average of up to 365 days before it, at least 60 days of history), checked from `AppContainer.onTransactionRecorded` for live, fresh purchases only, at most one a day, real rows only. Payday reminder = pure `PaydayReminder` run by the daily `PaydayReminderWorker`: the salary seen landing, else the set payday, up to 3 days late, once per pay cycle (20-day gap); the amount is the emergency fund's monthly step, else 10% of typical income. The weekly digest adds `AdviceEngine.forDigest` as its last line (`WhatChangedDigest.withTopAdvice`): nothing at LOW confidence, never a card payment, a quiet week still sends nothing. Weekday pattern = pure `WeekdayPattern` (13-week medians, zero days counted), a tier-5 card. Notification IDs: 9700 spend day, 9710 payday (`NudgeNotificationHelper`).


## Working notes: Repo check fixes (0.155.1 →, Dec 2026)
Tracker Part I in `MMbank-IMPROVEMENT-PLAN.md`; per-release entries at the end of `MMbank-FEATURE-LOG.md`.
- Parser: a built-in match with balance/limit words between its direction word (`kw` group) and the amount is deferred (`ParseGuards.introducesBalance`), like the card-product deferral, so the amount-first rules read the moved amount. Alphabetic currency codes need a non-letter before them. Arabic amount-first rules accept only a completed "تم خصم…" (never "سيتم", never a discount).
- One-time codes, declined and statement text never reach card-ending or built-in signature routing (`isNonTransaction`, `isStatementNotice`), and OTPs are redacted before the AI provider and its log. Keep both together: a parse miss goes to the AI.
- An AI category guess never overwrites an existing merchant rule.
- Pay Later follows the Demo partition (`isDemo`): screens observe plans/installments by `demoMode`; capture matching, retention, the advice and backups use the `...Real` flows only.
- Card statement maths (`CreditCardStatusCalculator`) converts the card's rows with `LedgerFx.toAccountCurrency` exactly like the balance side; never mix raw `tx.amount` with converted balances.
- Pay Later filing of in-no-account rows goes through `PayLaterRepositoryImpl.fileOnAccount` (balance-neutral, logged), never a raw `assignAccountIfNull`. Account delete clears plan and loan links in the same transaction.
- Budget alerts read the Budgets screen's statuses (rolled-up spend) via `CategoryHierarchy.selfAndAncestorIds` + `CategoryBudgetCalculator.pendingAlerts`.
- Editor screens close only after the write's Job completes (join, then navigate); never close straight after launching a write.
- Subscriptions: `SubscriptionRescan.plan` drops found series that `SubscriptionRadarEngine.hasStopped`; a found series at a new price re-prices the single matching user-owned row (`repricedRows`) instead of adding a twin. `scan()`/`detect()` stay purely historical.
- The app lock lives in its own window (`LockWindow` in `LockScreen.kt`, a full-screen Dialog added when `locked` turns true) so it covers open dialogs and sheets; when composition starts locked, `MMbankApp` is composed only after the first unlock. Don't move the lock back into the activity's composable tree.
- Widgets: every widget goes through `provideGated` + `WidgetGate` (locked, then hidden, over what's loaded) and reads `isLocked()` = `AppLockController.isEffectivelyLocked` (grace window expiry while backgrounded). A new widget must use the same path and never draw figures before the gate.
- Split groups keep money per currency: `GroupBalances.byCurrency` and `GroupExpenseForm.settlements` (never one pooled balance); an edit keeps the stored expense's date and currency (`GroupExpenseForm.expenseToSave`), and amounts go through `AmountInput.parse` (`GroupExpenseForm.parseFields`).
- Build the currency converter only with `LedgerFx.of(base, rates, accountCurrencies)`; the history pruner uses every real (non-Demo) account, whatever the Demo switch says.
- Category parents: two levels only, offered by `CategoryHierarchy.validParents` (editor and picker). Deleting or merging a category also repoints `pay_later_plans.categoryId`.
- Activity route arguments are applied once per back-stack entry (`ActivityDrillDown.shouldApply` + `rememberSaveable`), so a cleared filter stays cleared when the user comes back.
- Backup format 26 carries `loanAccountId`; a new transaction link column must go into `BackupTransaction` and both mappers.


## Working notes: App review (0.158.0 →, Dec 2026)
Tracker Part J in `MMbank-IMPROVEMENT-PLAN.md`.
- Every alert is built by `util/AlertNotifications.build` (tap intent + lock-screen privacy); helpers keep only their wording, channel, ID and permission check. A new alert needs an `AlertKind`, a route in `ui/navigation/AlertRoutes` (a child screen owned by a tab, never a tab root, or null for Home) and a case in `AlertRoutesTest`.
- The tap carries only the kind name (plus a row id); never read a route string from MainActivity's intent (it is exported). Launch extras apply only when `savedInstanceState == null`.
- Private alerts (`AlertPrivacy`: App lock or Hide balances on) are `VISIBILITY_SECRET`. A public version alone does not hide anything on phones that show all notification content.
- Alert buttons (0.182.0): `AlertNotifications.build(actions =, openLabel =)`. Buttons are explicit, immutable broadcasts to an unexported receiver, with `setAuthenticationRequired(true)`. The new-payment alert is opt-in (`newPaymentAlertsEnabled`, not in backups): pure `NewPaymentAlert` (`shouldSend`, `choices`: shop history → engine evidence with `fillWithRest = false` → most used), posted by `AppContainer.checkNewPayment` after `SETTLE_MILLIS` and a re-read, filed by `CategorizeActionReceiver` → `AppContainer.fileCategoryChoice` (row, split, shop rule). IDs 9800–9899.
- Screens (0.183.0): Insights only explains (no rows into Plan tools; one `InsightsSections.PLAN_TOOLS` link through `openTab(AppTab.PLAN)`). The Plan hub's order is `PlanEntry` order, sectioned by `PlanGroup` (each group contiguous, tested); Settings groups hold at least two rows (`SettingsGroupsTest`).
- Screen text (0.184.0): composables use `stringResource(R.string.…)`; a plain, unit-tested helper that returns text takes `say: Say = Say.English` (`ui/util/Say.kt`) and the screen passes `rememberSay()`. Every `say("key", "English", …)` needs the key in values and values-ar (`StringResourcesTest.everyScreenSaySentenceHasAStringResource`), and `englishLiteralsInScreensOnlyGoDown` caps English literals in `ui/screens` (lower `MAX_SCREEN_LITERALS` when you move some, never raise it). Leading/trailing spaces are trimmed in XML, a no-argument string must not contain `%`, and stored data (row notes) stays English.
- Screen text, part 2 (0.184.1): a sentence with an amount is worded whole with `moneySlot(n)` args and split back by `withMoney` for `MoneySentenceText` (`ui/designsystem/MoneySentence.kt`), never glued from pieces (a text ending in a space beside an amount loses its gap in Arabic); kind/source names come from `ui/util/EnumText` (`kindLabel`, `sourceLabel`; a new enum value needs `kind_*`/`source_*` strings). `stringResource`/`rememberSay()` only work in composable scope: a LazyColumn/LazyRow builder, `remember {}`, `scope.launch {}` and plain `(T) -> String` parameters are not (hoist the call, or make the parameter `@Composable`).
- Home's ViewModel reads the ledger through its own `transactions` / `ledgerEntries` streams (`ui/util/sharedLatest`, retried before sharing); a new Home card combines those, not `container.transactionRepository.observe…()` again. Don't make the repository's observers shared: snapshot callers use `.first()` right after writes and need a fresh query.
- Numbers and SMS text (0.184.2): typed numbers go through `AmountInput` (`ascii`, `wholeNumber`, `percent`; prefill a field with `fieldText`, never `toString()`/`toLong()`), money fields through `sanitizeMoneyInput` + `parseMoneyInput`, digit-only fields through `Digits.only` (`Char.isDigit` keeps Arabic digits, `toDoubleOrNull` rejects them). Raw SMS shown on a screen goes through `messageText(raw, hidden)` or `ChargeFilter.snippet(figureMask =)` (masker `domain/parser/MessageAmountMask`; `HideBalancesLintTest` pairs every shown message with a mask). The capture and AI logs stay unmasked.
- Safety footers (0.184.4): "never share your OTP", "will never ask for your PIN", "لا تشارك رمز التحقق" are set aside by `ParseGuards.SECURITY_ADVICE` before the non-transaction check; the message is still a code unless what is left has no OTP/code sign and shows money moved (done word or balance). A footer purchase with neither stays skipped. "Do not share it/this/the OTP" is never a footer.
- AI-suggested rules (0.184.3): `AiSelfHealingRuleGenerator` builds and checks the pattern on `TextNormalizer` text (what the parser matches), with numbers, letter-and-digit codes, month names, AM/PM and a 3-letter currency left variable and words exact. The amount is never an identifier or balance token, and `isNonTransaction` text makes no rule. Same-shape messages must give the same pattern (staging dedupes on it). Test a new case by parsing the next message with the rule through `TransactionParser`. The AI reply's amount is read with `AmountInput.parse`.

## Working notes: Every screen drawn and checked (0.185.0 →, Dec 2026)
Tracker Part M in `MMbank-IMPROVEMENT-PLAN.md`; per-release entries at the end of `MMbank-FEATURE-LOG.md`.
- One + per screen: the app-wide "Add transaction" + shows only where `TabRouting.showsAddPayment` says so (Home, Insights). A screen with its own + must not be in that list, or the two sit on top of each other.
- A lazy list whose first cards load late uses `rememberTopPinnedListState(…)` / `keepAtTop` (`ui/util/TopPinnedList.kt`), or it opens scrolled past them.
- Anything that navigates from outside the UI (alert, widget, share) goes through `navController.navigateOnceReady(route)`; a plain `navigate` can run before the graph is set.
- The monthly budget is a live container value: write it with `container.setMonthlySpendBudget`, read `container.monthlySpendBudget`. It is a calendar-month figure, so compare it only with this month's spending, never with a filtered total. A restore reloads it in `reloadAdviceSettings()`.
- Loan payments: a row with `loanAccountId` is planned by `LoanSchedule` (which reads a missing instalment or due day from the linked payments) and never by the subscription radar. After saving a LOAN account call `container.linkLoanPayments()`.
- Bar charts: pass whole labels (`BarEntry.label`, plus `name` for the readout); `axisLabelStep` picks which are drawn. Never shorten labels to make them fit.
- Colours (0.185.1): screens read `MMTheme.colors` / `MaterialTheme.colorScheme` only (`ObsidianTokens` colours are fixed dark leaf values). "Selected" is `secondaryContainer` / `onSecondaryContainer`, never `surfaceRaised`, and accent-coloured text must not sit on it. Anything the user operates is outlined with `borderControl` (at least 3:1, `ColorContrastTest`); `borderSubtle` / `borderStrong` are decoration.
- One of each part (0.185.1, ratcheted by `DesignLintTest`): `MMCard` for every neutral card (it always fills the width it is offered), `MMOutlinedButton`, `MMFilterChip` / `MMIconFilterChip` / `MMAssistChip`, `MMProgressBar`, `MMTabs`; Settings subpages and editors use `MMScaffold` with `onBack`. Anything drawn at a card's start edge uses `layoutDirection`.
- `MMTopBar` is transparent, so the scaffold's padding goes on the scrolling area (`Modifier.fillMaxSize().padding(padding)` before `verticalScroll`, or on the LazyColumn's modifier), never into `contentPadding`: otherwise text slides under the title. A list under a + ends with `bottom = MMSpacing.fabClearance`.
- Keyboard: MainActivity is `adjustResize` and `MMbankApp`'s root row has `imePadding()`, so every screen ends above the keyboard; screens don't add their own.
- Shares of a total are plain rounding (`sharePercents` / `shareLabel`) on every screen, so a category has one % everywhere; never nudge them to add up to 100. Goal progress is truncated on purpose (100% means done).
- Amounts in Account history's change lines are stored as plain numbers; show them through `valuesLabel(…, money =)`.
- Text order (0.185.2): a value goes into a sentence only through the app's own `stringResource` / `pluralStringResource` / `joinText` (`ui/util/StringResources.kt`, never Compose's), `say(…)` / `Say.join` in plain helpers, or `Context.sentence` / `countedSentence` (`util/Sentences.kt`) outside screens. They keep each value's own order (`BidiText`) only where it runs against the line. Never put direction marks in strings.xml and never one pair inside another: Android's line layout scrambles nested ones. A sign (−, ×, ≈) belongs to the value, not the template. Plurals take the count as `%s` (`count.toString()`).
- In Arabic the type scale is `forRightToLeft()`: each paragraph follows its own first letter. A value at the end of a row uses `rowEndAlign()`, not `TextAlign.End`; `AmountText` is always left to right.
- Dates (0.185.2): `rememberDateText()` on a screen, `say.dates()` in a plain helper, `DateText.English` only inside text that is still English. No formatter in a top-level `val` and no `ofPattern` under `ui/` (`DesignLintTest.OWN_DATE_FORMAT`). Periods are named by `periodLabel`. Digits are always 0-9 (`Locale.US` formatting).
- Splits: every balance is per currency, the list too (`GroupBalances.mine`).
- Activity rows (0.186.0): what a row says is the pure `activityRowText` (`ui/screens/transactions/ActivityRow.kt`); chips appear only when they hold a value or something is needed (`DataHealth.needsReview`, `tx.needsAccount`). Row actions are also TalkBack custom actions. The hero's comparison and its caption come from one `ComparisonPeriod` (`ActivityComparison.kt`).
- Accounts (0.186.0): the accounts come right after net worth; account actions live in the ⋮ menu; the headline figure is `accountHeadline` (a loan leads with what is still owed, unsigned, because net worth ignores it).
- Every tab root handles a second tap on its tab with `OnTabReselected(tab) { … backToTop(it) }` (`ui/util/TabReselect.kt`); a new tab root needs it too.
- An empty list says why: a loading state until the data was read once (`loaded` in the UI state), "Clear filters" when filters hide everything, else what to do first.
- Plan tools (0.187.0): `AppContainer.upcomingPayments` is the one list behind Upcoming and the Plan tab's line; `dueLabel` (`ui/util/DueText.kt`) words every due date. A message with Undo is an `UndoEvent` shown by `rememberUndoSnackbar` (`ui/util/UndoSnackbar.kt`), and its list uses `rememberTopPinnedListState` so a restored row is seen. Bill edits go through the pure `BillEdit`. Rewards: an empty spend field means the estimate (`CashbackSpendEstimator`), a typed 0 means 0.
- Paid (0.188.0): one action for bills and Pay Later, `PaidFlow` + `PaidDialogHost` (`ui/screens/paid/`), owned by the screen's ViewModel. Never add a second "mark paid" path: it finds the payment in Activity first (pure `PaymentFinder`), then records or just marks, with Undo (`BillEdit.undoPaid`). Only a provider bill takes the paid amount as its new amount.
- Pay Later lists purchases (`PayLaterSummary.purchases`), not payments. `PayLaterAutoMatch.matchRecorded` may also claim an installment marked paid with no row, only when the message names the provider.
- `UpcomingPayments.Item` carries `sourceId` / `installmentId` / `key`: a row opens its own item, and lists key on `key`, never on name and date.
- Subscriptions and bills (0.189.0; DB 54, backup 27): everything a user does to a subscription goes through `SubscriptionActions` (shared by the list and `SubscriptionDetailScreen`; a detected row becomes the user's, with its charges linked, before it changes). `Subscription.endedAtMillis` = the user said it ended: the row stays, is skipped by every total, reminder, plan and report, and `SubscriptionRescan` clears it when a later charge arrives. A new consumer of subscriptions must skip `dismissed` and ended rows. A user-owned row answers to its own name and to the names on its linked charges.
- `Bill.payee` is learned from the payment the user picks (`BillEdit.payeeToLearn`, in `PaidFlow`); `BillPayee` decides what counts as a payment of it (0.5-2x the amount) and `BillAutoMatch.matchPayee` keeps the bill's own amount. Only provider bills (`providerKey`) take the paid amount.
- Settings and Search (0.190.0): a Settings page has one name, `SettingsEntry.title(say)` (menu, title bar, Search), and one menu line, `SettingsEntry.about(state, say)`, that says how it is set (`SettingsText.kt`). Pages are built from `SettingsParts.kt` (`SettingsSubpage`, `SettingsSection`, `SettingsSwitchRow`, `rememberMessageSnackbar`). Search places come from `SearchDestinations.all(say)` and keep their English name as a keyword; results stay grouped by kind.
- A card that holds only `ListRow`s takes `contentPadding = PaddingValues(vertical = MMSpacing.xs)`: `ListRow` already pads itself. `assignmentReason` explains only automatic choices.
- Text in both languages (0.191.0): everything worded in `ui/` has en/ar strings (`MAX_SCREEN_LITERALS` = 4). A name built from an enum (`palette_*`, `motion_*`, `background_*`, `health_*`) must be listed in `StringResourcesTest.everyNamedChoiceHasItsTextInBothLanguages`. Line breaks inside a string are written `\n`.
- Text worded in `domain/` (0.192.0) takes `say: Say = Say.English` as its last or defaulted argument; ViewModels pass `container.say`, screens `rememberSay()`. The string lint covers the whole app, so every `say("key", …)` needs both languages. Enums keep no display text: they have `label(say)`. Stored text stays English and is worded again when shown (`BalanceNeutralFiling.summaryIn`). The Copilot reads English questions only and names periods in English; `CopilotRangeText` words them, so a new period in `CopilotQueryParser` or `previousWindow` needs a case there.
- Rows with more than one action use `MMMoreMenu` (tap = edit or open, the rest in ⋮). The rule editor's state is the pure `RuleDraft`; testing a rule (`preview`, `RuleHistoryTester`) never needs a name and ignores the sender filter, because the pasted text has no sender.
- Pop-ups and forms (0.193.0): every pop-up is `MMAlertDialog` (questions `MMDialog`, one line of text `MMTextDialog`, dates `ui/components/DateDialogs.kt` / `DatePickField`), never Material's own. It has one fixed width on purpose: left to itself Android lays a dialog out twice per pass, at two widths, and a field label that wraps at only one of them never settles. The body scrolls; a lazy-list body passes `scrolls = false` and gives its list `weight(1f, fill = false)` when something follows it. A pop-up people type in passes `form = true` (a touch beside it doesn't close it). It asks for `SOFT_INPUT_ADJUST_RESIZE` itself, or Save ends up behind the keyboard.
- Fields (0.193.0): money is `MoneyField`, a balance that can be below zero `SignedMoneyField` (±), any other one-line field names a `MMKeyboard` (`.last()` on the last field, so its key says Done). Choices are `MMRadioRow` / `MMCheckRow` / `MMSwitchRow`; two or more buttons side by side are `MMButtonRow`; two short fields are `MMFieldPair`; an icon field keeps one symbol (`EmojiInput.lastSymbol`). `DesignLintTest` checks all of these. A card's or loan's debt is asked as "What you owe" and signed by `QuickAddPlanner.entered`; the stored rate and tolerance are prefilled with every decimal (`BigDecimal.valueOf`), never `fieldText(Double)`, which rounds to cents.
- Speed (0.194.0): nothing goes over the whole ledger on the drawing thread. A page state needs `.flowOn(Dispatchers.Default)` before `stateIn` (`BackgroundWorkTest`), one-off work uses `offMain` (`ui/util/OffMain.kt`). One row = `observeTransaction(id)`, "something changed" = `observeChanges()`, a count = `observeUncategorizedCount()`; never load every payment for these. A text field reads its own immediate flow (`TransactionsViewModel.filters`), never a state computed in the background, or it loses letters.
- Pure questions about a shop's name are cached with `Remembered`. In a filter over the ledger compare time, currency and amount before the name. `SubscriptionRadarEngine.chainFrom`'s early exits must keep giving the plain rules' answers (`SubscriptionRadarSpeedTest`).
- The `debug` build is what people install, so it is `isDebuggable = false` (Android can compile it, private files stay private) with `src/main/baseline-prof.txt`; `checkReleaseBuilds = false` keeps lint from running. Imports run in `AppContainer.messageImports`, not in a view model.
- MainActivity handles turning, dark mode and text size itself (`configChanges`): read sizes from `LocalConfiguration` / `LocalDensity` in composition, never once at start.
- The answer to a tap is visible (0.194.1): a message goes through `rememberMessageSnackbar` (or `SettingsSubpage(message =)`), never a `Text` in the page (`DesignLintTest`). A result that opens further down clears the focus and is scrolled into view, only when it arrives during this visit.
- Pay Later dates (0.195.0): `reschedule(dueDates)` moves several unpaid payments at once; where the later ones go is the pure `PayLaterSchedule.followingDates`. `deletePlan` puts a hidden full-price purchase back into spending only when no payment of it is in Activity (`PayLaterPayment.purchaseCountsAgain`), never otherwise. The Pay Later screens show `PayLaterViewModel.events` (Paid and date changes), not `paid.events` alone.
- Every change a user asks for goes through `container.userAction(what)` (0.196.0): it runs in the app's scope, so leaving the page never stops it, and a failure is logged and said (`ledgerNotices`). Await it only to act on the outcome (an editor closes only on success). Loops use `forEachThenFail`. `recordError` alone is for background reads (`DesignLintTest.ONLY_LOGGED`). Long work on all the data (restore, export, Demo) goes through `container.pageWork`, one at a time, which words its own outcome. A document the user picked is written with `replaceDocument`, never `openOutputStream(uri)`.
- Currencies (0.197.0): a currency is only ever picked with `CurrencyField` (`ui/components/CurrencyPicker.kt`, `DesignLintTest.TYPED_CURRENCY`); what counts as a code, its names and the list are `domain/model/Currencies` (`codeIn`, `isCode`: 3 letters or a listed coin). The main currency is `container.defaultCurrency` and is changed only with `container.changeDefaultCurrency`, which turns the stored rates around (`RateTable.rebase`) so nothing is left unconverted; budgets and caps are plain numbers and don't convert.
- Rates are fetched only through `container.ratesUpdater` (automatic while the app is open: a foreign currency in use and rates over 12 h old; `refreshNow()` for a tap). A failed fetch is worded by `ratesErrorText` / `binanceErrorText`, never with the exception's text.
- A long list in a pop-up is a `DialogList`, never a plain `LazyColumn`: it draws the line that says there is more.
- Adding (0.198.0): a screen's + is `MMScaffold(addLabel =, onAdd =)` (tab roots: `MMAddButton` + `rememberAddButtonState`), never a `FloatingActionButton` of its own (`DesignLintTest`). A list the user adds to has `rememberNewRowSpotlight(listState, ids)` with `Modifier.spotlight(id in newRow.lit)` on the row and `newRow.expect()` just before the write; `ids` stay null until the list was read once.
- Every change of the backup format raises `BACKUP_FORMAT_VERSION`: older versions of the app refuse the file by it.
- State that survives Android closing the app (0.199.0): what a person typed, picked or opened is `rememberSaveable`; a dialog about a row keeps the row's id with `rememberOpenRow(rows, idOf)` (`ui/util/OpenRow.kt`), never the row in plain `remember`. A state holder needs a `Saver` (`ChargeSearch.Saver`) or is `Serializable`; a map's `.keys` needs `.toSet()`. A form keyed on loaded data is composed only after `loaded`. Never save a PIN or password. Menus and confirmations stay plain `remember`.
- Counted words (0.199.0): a number and its noun go into a sentence as one value (`say.days(n)` / `weeks` / `months` / `years` in `ui/util/CountText.kt`, `say.counted("key", n, one, other)`, or `pluralStringResource`), never as `%1$s` followed by a fixed noun; every Arabic plural has all six forms (`StringResourcesTest`). `count_*` are the forms used after a preposition. The Plan tab's lines (`PlanStatus`) speak `Say` too.
- `AmountText` is left to right unless the figure carries an Arabic word (`figureDirection`).
- Room for names and amounts (0.199.1): a name with an amount beside it is `SideOrBelow(start, end)` (the amount goes under when the name has no room), a figure that must stay on one line is `FittedText` or `fitWidth = true`, never an ellipsis. An amount in text is always `moneyLabel` ("1,234.50 AED"), a range `moneyRangeLabel`, an estimate has ≈ in front. A pushed page's title may take two lines, a tab root's never.
- Read aloud (0.199.1): `MoneyText(figure = true)` for a balance, a price or a total; without it TalkBack says what happened ("spent", "transferred"). `AmountText` describes itself; better words go on its `modifier`. A button that stands once per row uses `ButtonText(text, about)`. `MMProgressBar` is silent, so the sentence next to it must hold the figures.
- List keys (0.199.2): two items with one key in a lazy list close the app. A key is unique across the whole list, headings included (`Currencies.Group.listKey`; "ALL" is a currency). Rows that move between sections come from one flow split in memory (`SubscriptionLists.of`), never from one query per section, which can overlap for an instant.
