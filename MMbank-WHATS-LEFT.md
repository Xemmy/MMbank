# MMbank — what is left (after 0.203.7, 27 Dec 2026)

Sources: Parts J, L and M of `MMbank-IMPROVEMENT-PLAN.md`, the working notes in `CLAUDE.md`, and the "Not covered by CI" lists in `MMbank-FEATURE-LOG.md`. What each release did, with its CI runs, is in the feature log.

## 1. Where things stand

Nothing is half done. Still English in Arabic, on purpose: exported files, the capture log, stored notes, the built-in category names, and the questions the Copilot understands.

Waiting on the user (nothing is blocked by it):
- The real messages of one transfer, with private numbers hidden: everything the bank sent for it and, when the money went to an exchange or broker, what arrived there. No real pair has been seen, so the merge of 0.203.4 is built on the two wordings in the tests. Also a few from du and Tabby.
- After the next Tabby payment: whether it shows once, on the right card (or as Tabby balance).
- Screenshots of anything awkward.

## 2. Small known gaps

Settings' capture line does not repeat Home's "no bank messages for longer than usual" warning (0.203.4).

Limits of "one transfer counts once" (0.203.4):
- A fee included in the deduction makes the amounts differ, so it stays two payments.
- A deduction more than 15 minutes later that prints nothing to match is offered in Activity, not merged by itself.
- If a bank sends only the order, and another plain deduction of the same amount follows within 15 minutes, the two become one. The balance check shows the difference.
- Two banks heard only through a messaging app's notifications can be told apart only by the account endings they print.

Limits of "a Tabby purchase counts once" (0.203.7):
- A payment from the Tabby balance is seen only through Tabby's notification; without it, it is not counted.
- A bank message of the charge that comes more than 12 hours after Tabby's stays a second row until the split is reviewed.
- The 5% allowed for Tabby's fee could match another Tabby payment of nearly the same amount in the same week; it can be unlinked on the Pay Later page.

## 3. Next, only when the user asks

**Money you move to yourself is not spending (0.204.0).** Today a transfer counts as spending until its type is changed. The app remembers that only by name, and many bank messages name nobody.
- A bank transfer asks "Where did it go?" instead of "Add category": someone else (spending, as now); one of my accounts (last used first, or "New account…"); my own, not in the app (not spending).
- The other account goes up. In another currency the amount is filled in from the rate and can be corrected. Both sides are linked, with Undo. It also works for money coming back, between two outside accounts, and for several payments at once.
- An arrival that was already captured is linked, so nothing is added twice. Suggest it when both are within a day and within 3% in value: one tap, never automatic.
- With the Binance connection on, its balance comes from Binance and the move adds nothing. If there is also a hand-kept Binance account, only one of the two counts in net worth.
- An investment account's value can be corrected by hand (`BalanceChangeReason.MARKET_VALUE` exists). Activity shows a linked move as one line.
- Code: a new pure `domain/ledger/OwnMove.kt`, amounts through `LedgerFx`. Reuse `TransferLegs`, `linkAsTransfer`, `LedgerRepository.setKind` and `historyOnly`. Screens: `TransactionDetailSheet.kt`, `ActivityRow.kt`, `TransactionsViewModel.kt`. No database change.

**Fewer taps, calmer screens (0.205.0).**
- Home: one "Due soon" card (bills, cards, Pay Later, loans; overdue or due within 7 days; four rows, then "See all") instead of `CardsDueCard`, right under Net worth and with the same id `cards_due`. A tap opens the item, a circle marks it paid with Undo. "This week" stops repeating those payments. Reuse `AppContainer.observeUpcoming`, the rows of `UpcomingPaymentsScreen.kt`, `PaidFlow` and `PaidDialogHost`.
- Every figure once on Home. Home's ViewModel should read `container.today`, not `LocalDate.now()`, where it still does.
- Activity: shorter rows. Category and person without boxes but still tappable; the account as "BANK ••1234".
- A new payment opens ready to type the amount. Up to three shops used before are offered while typing, and `container.typedCategory` fills in the category.
- Count the taps for ten everyday tasks and shorten the long ones.

**After that:** random use on a tablet and in Light mode.

**Not now:** the encryption library (`android-database-sqlcipher` 4.5.4 is not built for phones with 16 KB memory pages; moving to `net.zetetic:sqlcipher-android` needs its own release after a confirmed backup).

## 4. Subscriptions, bills and Pay Later: not done

- Tamara and other Pay Later providers: only if the user uses them (needs a real SMS).
- du's receipt: five likely wordings (three English receipts, one Arabic, the bank's own SMS) are read and mark the bill paid since 0.192.1. The user's real SMS is still to be compared.

## 5. Check on the phone

CI proves logic and that the APK builds. It does not show rendering, navigation, notifications or permissions.

- Activity: a Tabby purchase offered as "counted twice" is fixed by reviewing it; the next Tabby payment shows once.
- Activity: a transfer that was counted twice before is offered under "recorded twice"; after a merge the account's balance is right. If the balance was once corrected by hand because of a double, the merge moves it again and the balance check shows the difference.
- The next real transfer shows once.
- Settings: the "Capture & permissions" line is not red when only the battery setting is missing, and is red when Home says capture was cut off.
- With "Hide balances" on, the next alert shows no amount.
- Settings → Demo mode: Pay Later has a purchase, two of four paid.
- Settings → Backup & restore: "Back up now" says "Backup saved". After a delete of that folder it says why it failed.
- Settings → Notifications: a bill, card or Pay Later reminder comes at about 9 in the morning and opens its own page.
- The home-screen widgets: nothing is cut, small or large.
- With Arabic on: Home, Activity and a payment's sheet read in the right order.

Dev APK: https://github.com/xemmy/mmbank/releases/download/dev-claude-mmbank-local-ai-parsing-4cfi14/MMbank-dev.apk

## 6. Not planned

Everything from the pasted v37→v40 proposal (migration drafts, PeriodWindow spec, Part F checklists, ISO-week handling) was already shipped in 0.109–0.121 or does not apply.

## 7. Plan: smarter automatic categories from a shop list (built in 0.161.0–0.164.0 and kept as the design; not done: step 2b, brands imported from OpenStreetMap's list)

Goal: far fewer rows land in Uncategorized, without ever overriding what the user chose. The app should know what kind of place a merchant is (supermarket, pharmacy, café, fuel station…) from a bundled list of shops, and turn that type into one of the user's categories.

### 7.1 How it works today (checked in code)

Capture (`TransactionRepositoryImpl.recordParsed` → `CaptureCategoryResolver.resolve`):

1. **Learned merchant rule** (`CategoryMatcher`: exact name, then `MerchantNormalizer.key`, then regex). Source `LEARNED`. Always wins.
2. **Pending AI suggestion** for that merchant: the row stays uncategorized and waits for review.
3. **Keyword guess** (`MerchantCategorizer`): about 150 hand-written keywords in 11 buckets, first bucket wins, mapped onto a same-named category (`CategoryMigrationMapping`). Source `KEYWORD`.
4. Otherwise uncategorized (`DEFAULT`). The Review / Uncategorized queue and `CategorySuggestionEngine` take it from there.

Weak points:
- The keyword list is small, mixes brands with generic words ("store", "mall", "shop"), and has no idea of merchant *type*. A shop it hasn't heard of is a miss.
- Bank SMS spell merchants badly: `CARREFOUR MOE 1234 DUBAI AE`, `SP * SHOPNAME`, `PAYPAL *XYZ`, `CHECKOUT.COM*…`, branch numbers, LLC/FZE/TRADING suffixes. Some of that noise stops a match.
- There is no Arabic merchant vocabulary (مطعم، صيدلية، سوبرماركت، بقالة).
- Multi-purpose brands (Careem rides / food / Quik, noon / noon Food, Amazon, Apple.com/bill) get one fixed answer.
- AI suggestions return a free-form category name per transaction instead of one answer per merchant.

### 7.2 Step 0: measure before changing anything

- Add a pure `CategoryCoverage` report (Data health or a debug row in Settings → Data): share of real debit rows (and of spend) by `categorySource` (USER / LEARNED / KEYWORD / AI / DEFAULT), plus the **top 50 uncategorized merchant keys** with row counts and totals.
- Ask you for a screenshot of that list. It is the tuning list for everything below, the same way the Subscriptions `?` dialog was. Record the baseline number in the feature log so each later step shows a measured gain.

### 7.3 Step 1: a merchant-type taxonomy

- New `domain/categorize/MerchantType.kt`: a fixed enum of about 40 types, finer than the categories, for example `SUPERMARKET, CONVENIENCE, BAKERY, BUTCHER, RESTAURANT, CAFE, FAST_FOOD, FOOD_DELIVERY, FUEL_STATION, CAR_WASH, PARKING, TOLL, TAXI_RIDE, PUBLIC_TRANSPORT, CAR_SERVICE, PHARMACY, CLINIC, HOSPITAL, DENTIST, OPTICIAN, GYM, SALON, CLOTHING, ELECTRONICS, HOME_FURNITURE, DEPARTMENT_STORE, ONLINE_MARKETPLACE, BOOKS_STATIONERY, TOYS, CINEMA, STREAMING, GAMING, APP_STORE, AIRLINE, HOTEL, TRAVEL_AGENCY, TELECOM, UTILITY, GOVERNMENT, EDUCATION, INSURANCE, CHARITY, BANK_FEE, MONEY_TRANSFER, ATM`.
- One pure table `MerchantTypeMapping`: type → default `SpendingCategory` (CAFE → DINING, PHARMACY → HEALTH, TOLL → TRANSPORT…) and default `spendKind` (need / want), so the Money coach's needs/wants split also gets better.
- That category is then mapped onto the user's own categories by name through the existing `CategoryMigrationMapping` bridge.
- **Decided: new starter categories are fine.** Types with no good home today get their own starter category (added to the seed for new installs, and created for existing users the first time a row needs one, with a matching emoji and chart colour): **Coffee** (CAFE), **Personal care** (SALON, GYM → or a separate **Fitness**), **Education**, **Government & fees** (GOVERNMENT, TOLL fines), **Home** (HOME_FURNITURE), **Kids** (TOYS), **Insurance**, **Charity**, **Car** (CAR_SERVICE, CAR_WASH). A user who renames or deletes one keeps that choice: the app never re-creates a deleted starter category, it falls back to the broader one (Coffee → Dining).

### 7.4 Step 2: the shop list (bundled, offline)

- **Decided: cover the top 500 brands and companies.** First release target is at least 500 checked brands, roughly:

  | Group | Brands | Examples |
  |---|---|---|
  | UAE groceries & convenience | 40 | Carrefour, Lulu, Spinneys, Union Coop, Choithram, Waitrose, Viva, Nesto, Grandiose, Al Maya, ZOOM, Kibsons |
  | Fuel, cars, transport, parking, tolls | 40 | ADNOC, ENOC, Emarat, Salik, RTA, nol, Careem, Uber, Yango, Hala, Mawaqif, Darb, Ekar, Udrive |
  | Restaurants, cafés, fast food, delivery | 90 | Talabat, Deliveroo, noon Food, Careem Food, Starbucks, Costa, Tim Hortons, %Arabica, McDonald's, KFC, Hardee's, Al Baik, Shake Shack, Five Guys, Operation Falafel, Al Reef Bakery |
  | Shopping: fashion, electronics, home, department, online | 110 | Amazon, noon, Namshi, Sharaf DG, Jumbo, Virgin Megastore, Emax, IKEA, Home Centre, Pan Emirates, Centrepoint, Max, Splash, H&M, Zara, Nike, Decathlon, Ace, Dragon Mart, Shein, Temu, AliExpress |
  | Health, pharmacy, beauty, fitness | 50 | Aster, Life Pharmacy, Boots, BinSina, Medcare, Mediclinic, NMC, Thumbay, Sephora, Faces, Fitness First, GymNation |
  | Telecom, utilities, government | 30 | du, e&/Etisalat, DEWA, SEWA, ADDC/TAQA, FEWA, ICP, GDRFA, Dubai Police, Tasheel, Amer, Tawjeeh |
  | Entertainment, streaming, apps, games | 50 | Netflix, OSN+, Shahid, Spotify, Anghami, YouTube, Apple, Google Play, PlayStation, Steam, VOX, Reel, Novo, Dubai Parks |
  | Travel: airlines, hotels, booking | 50 | Emirates, flydubai, Etihad, Air Arabia, Wizz, Booking.com, Agoda, Expedia, Airbnb, Marriott, Hilton, Rotana, Jumeirah |
  | Finance, transfers, insurance, education, charity | 40 | Al Ansari, LuLu Exchange, Western Union, Wise, Tabby, Tamara, AXA, GIG, Taaleem, GEMS, Emirates Red Crescent |

  Picked by how often a brand is likely to appear on a UAE resident's card: big chains with many branches, the main apps, every biller and government channel, then global chains present in the UAE. The list grows from your misses (Step 0) and the OSM import after that.
- Each brand gets its common SMS spellings as aliases (e.g. `MCDONALDS`, `MC DONALDS`, `MCD`, `ماكدونالدز`), checked against real SMS where you have them.
- A versioned asset `app/src/main/assets/merchant_directory.json` (or a generated Kotlin table if parsing at startup is too slow): `brandKey → { type, display name, aliases[], arabic[], countries[] }`.
- Where the list comes from:
  1. **Curated UAE / GCC core** (hand-checked, highest priority): supermarkets, fuel, delivery, telecoms, malls' anchor stores, pharmacies, clinic chains, airlines, government (RTA, ICP, DEWA…), using the brands already in `MerchantCategorizer`, `NeverSubscription` and `BillDetector.PROVIDERS` as the start.
  2. **OpenStreetMap's name-suggestion-index** (brand names with OSM tags such as `shop=supermarket`, `amenity=pharmacy`, and the countries they operate in). Keep brands tagged for AE/SA/GCC plus worldwide chains (Starbucks, IKEA, Zara…), map each OSM tag to a `MerchantType`. **Check the licence (NSI code and the ODbL/Wikidata data behind it) before shipping**; if it doesn't fit, use it only as a reference while curating by hand.
  3. **Your own misses** from the Step 0 list, added by hand each round.
- Built by a small script under `tools/` (not in the app, not run by CI) that merges the sources, with curated entries overriding imported ones and a blocklist for dangerous names ("emirates" is an airline, a mall and a bank; generic words; brands under 4 letters).
- Ship it inside the APK: no network calls, nothing about the user's spending leaves the phone. Size target under ~300 KB. List the asset's version in Settings → About.

### 7.5 Step 3: cleaner merchant names before the lookup

- Extend `MerchantNormalizer` (or a new pure `MerchantCleaner`) to strip:
  - processor prefixes: `SP *`, `SQ *`, `PAYPAL *`, `CHECKOUT.COM*`, `PAYTABS*`, `NETWORK INTL`, `GOOGLE *`, `AMAZON MKTPL*`; note them as "paid via" instead of dropping the information;
  - store / branch numbers, terminal IDs, city and country tails (`DUBAI AE`, `ABU DHABI`, `ARE`), legal suffixes (`LLC`, `FZE`, `FZCO`, `L.L.C`, `TRADING`, `EST`);
  - Arabic: fold letter variants (أ/إ/آ → ا, ة → ه, ى → ي), Arabic digits through `util/Digits`.
- Tests built from real SMS merchant strings (yours, from Step 0) → expected key.

### 7.6 Step 4: the matcher

Pure `MerchantDirectoryMatcher.match(cleanedName, rawText) → DirectoryHit(type, brand, confidence)?`:

1. Exact brand key or alias.
2. The longest brand phrase inside the name, whole words only, at least 4 letters (same safety rule as `MIN_BRAND_LENGTH`).
3. Generic type words, English and Arabic (`cafe/café/كافيه`, `restaurant/مطعم`, `pharmacy/صيدلية`, `supermarket/سوبرماركت`, `baqala/بقالة`, `laundry`, `salon/صالون`, `garage`, `petrol`), at lower confidence. These replace today's generic words in `MerchantCategorizer`.
4. Multi-purpose brands get a small rule set from the SMS text and amount (e.g. Careem with "food" → FOOD_DELIVERY, else TAXI_RIDE; `noon food` before `noon`). Where a brand can't be told apart, return LOW confidence so the row goes to review instead of a wrong guess.

### 7.7 Step 5: where it fits in capture (order of trust)

**Decided: fill automatically, always easy to change.** A shop-list or AI guess goes straight onto the row (no review needed). Changing it is one tap from the row's detail sheet or the Activity long-press, and the change teaches the merchant rule so the next payment there follows it. The editor's line says where the category came from ("From the shop list: Café", "Guessed by AI: Café") so a guess is never mistaken for a choice.

1. User's choice / learned merchant rule (`USER`, `LEARNED`): unchanged, always wins.
2. **User's type rule** (new, optional): "Put every café in *Coffee*". One small table `merchant_type_category(type, categoryId)` (Room migration + `MigrationSqlTest` + backup format bump), set from the detail sheet ("Always file cafés here").
3. **Directory hit** at HIGH / MEDIUM confidence → new `AssignmentSource.DIRECTORY` ("From the shop list: Supermarket" in the editor's explanation line). Check first how `categorySource` is stored; if it's the enum name as TEXT, a new value needs no migration, otherwise add one.
4. Old keyword guess (`KEYWORD`), kept as a fallback while the directory grows.
5. AI (below), then uncategorized.

`CaptureCategoryResolver` gains the new inputs and stays pure. `AiConfidenceScorer` treats a directory hit as stronger than a keyword hit.

### 7.8 Step 6: AI only for what's left, once per merchant

**Decided (19 Dec 2026): offline first, AI when offline fails.** The shop list, cleaner and matcher (Steps 1–4) run on every capture with no network. Only when they fail does the AI step run.

"Offline fails" means one of:
- no directory hit and no keyword hit;
- a LOW-confidence hit (a generic word only, or a multi-purpose brand it can't tell apart);
- the user rejected the offline guess for this merchant before (so the shop list is wrong for it).

How the fallback runs:
- It uses whichever AI the user set up (`AiProviderMode`): **LOCAL** (on-device LiteRT, `LocalAiManager`, nothing leaves the phone) or **ONLINE** (opt-in cloud API). It goes through the existing gates (`AiForwardGate`, `AiDailyBudget`, `AiPayloadRedactor`, `AiCallLogStore`). No AI set up → the row stays uncategorized for review, as today.
- It runs in the background (`AiParsingWorker`, or a sibling worker), never blocking capture: the row is saved first, then updated.
- A HIGH-confidence AI answer for a merchant fills the row (new `AssignmentSource.AI`, "Guessed by AI: Café", one tap to change). A lower-confidence answer stays a suggestion in the review queue. (Decided: HIGH answers fill directly, see 7.14.)
- Rows already waiting are batched: one AI call covers up to ~20 unknown merchants, so a bulk import or the backlog card (Step 7) doesn't burn the daily budget.
- Each answer is checked: it must be a known `MerchantType` (else treated as "unknown"), and "unknown" is cached too, so the same merchant isn't asked again for 30 days.
- A merchant the AI answered **and the user then confirmed** is added to a local "learned shops" list on the phone and becomes a `LEARNED` rule; it never goes back to the AI.
- A merchant the directory doesn't know goes to the AI provider with **only the cleaned merchant name** (never the SMS, amounts or card digits). The prompt asks for one `MerchantType` from the fixed list, or "unknown".
- Cache the answer per merchant key (new small table or reuse `merchant_category_mappings` with a source flag), so each merchant is asked about once, not once per transaction.
- AI answers stay suggestions for review, as now. They never overwrite a merchant rule (existing rule I-notes). Accepted answers become the user's rule.

### 7.9 Step 7: fix the backlog, with the user in control

- A "Sort uncategorized with the shop list" card in the Uncategorized queue / Data health: a preview **grouped by merchant** ("CARREFOUR ×23 → Groceries", "ENOC ×9 → Fuel"), accept or change each group, or accept all.
- Only rows with source `DEFAULT` or `KEYWORD`, real (non-Demo) rows, never rows in a Pay Later split (`PayLaterAttribution`), transfers, or closed months unless confirmed.
- Accepting a group writes the rows and teaches the merchant rule (existing `learnMapping`), so future captures are `LEARNED`.

### 7.10 Step 8: learn from corrections

- When the user changes a `DIRECTORY` or `KEYWORD` guess, the merchant rule learns as today, and the miss is counted per type (`DirectoryFeedback`: type → corrected-to counts, local only). If one type is corrected to the same category 3 times, offer the type rule from 7.7 ("Always put cafés in *Coffee*?").
- `LearningAccuracy` (advice) reports directory accuracy next to the existing learning accuracy.

### 7.11 Tests (pure JVM, per step)

- Taxonomy: every `MerchantType` maps to a category and a spend kind; every category it maps to exists in the starter set.
- Directory asset: valid JSON, unique keys, every type valid, no brand under 4 letters, none on the blocklist, size under budget, and every brand in `MerchantCategorizer.BRAND_TOKEN_SET` present with the same category.
- Cleaner and matcher: real-SMS fixtures, the C.1 misfires (Palace, Smart, Halal, Private) still miss, ambiguous brands return LOW.
- Resolver: order of trust, `USER`/`LEARNED` never overwritten, AI pending still blocks.
- AI fallback: asked only when offline fails (no hit, LOW confidence, offline guess rejected); never for a merchant with a rule or a cached answer; batching; an answer outside the type list counts as "unknown"; only the cleaned name is in the prompt.
- Backfill planner: only allowed sources and rows, grouping, Demo partition, Pay Later and closed months skipped.
- Migration (if the type-rule table is added): `MigrationSqlTest.addedTables`, schema version strings, backup round-trip.

### 7.12 Delivery order and versions

| Step | What | Version | Schema change |
|---|---|---|---|
| 0 | Coverage report + top uncategorized merchants | 0.160.0 | no |
| 1–4 | Taxonomy, curated shop list (UAE core), cleaner, matcher, `DIRECTORY` source at capture | 0.161.0 | probably no (check `categorySource` storage) |
| 7 | Backlog sorting card | 0.162.0 | no |
| 2b | Imported brands (NSI, after the licence check), more Arabic | 0.162.x | no |
| 6 | AI per-merchant type, cached | 0.163.0 | yes (cache) or reuse mappings |
| 5b, 8 | User type rules, correction feedback | 0.164.0 | yes (`merchant_type_category`) |

Each step: version bump, tracker entry in `MMbank-IMPROVEMENT-PLAN.md`, feature-log entry with "Not covered by CI" (the new card, the preview sheet, the editor explanation line), and a new coverage number from your screenshot.

### 7.13 Risks

- **Wrong guesses are worse than misses.** Hence the confidence levels, whole-word brand matching, the blocklist, and review for anything unsure.
- **Stores that sell everything** (Carrefour, Lulu, Amazon, noon): the shop list gives the usual answer (Groceries / Shopping); one-off differences stay a manual edit, or a split.
- **Licence** of imported shop data: check before shipping; the curated core works without it.
- **APK size and startup**: load the directory lazily on first capture, keep it as a compact map.
- **Privacy**: the list is local; only the cleaned merchant name, never the SMS, goes to AI, and only for misses.

### 7.14 Decisions (19 Dec 2026)

1. **Fill automatically**, change with one tap (7.7). This applies to HIGH-confidence AI answers too (7.8); LOW confidence still goes to review.
2. **New starter categories are fine** (7.3).
3. **Cover the top 500 brands and companies** (7.4), UAE-first.
4. ~~Is the AI step wanted at all?~~ **Answered:** offline first; AI solves what offline can't (see 7.8).
