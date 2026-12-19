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

## 7. Plan: smarter automatic categories from a shop list (not started)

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
- That category is then mapped onto the user's own categories by name through the existing `CategoryMigrationMapping` bridge. Nothing new is added to the user's category list automatically.

### 7.4 Step 2: the shop list (bundled, offline)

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
- A HIGH-confidence AI answer for a merchant fills the row (new `AssignmentSource.AI`, "Guessed by AI: Café", one tap to change). A lower-confidence answer stays a suggestion in the review queue. Whether HIGH answers fill directly or always wait for review follows the answer to question 1 below.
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

### 7.14 Questions for you before starting

1. Should the shop list fill categories **directly** at capture (like the keyword guess does now), or only **suggest** them in the review queue?
2. OK to add new starter categories if a type has no match in your list (e.g. Coffee, Personal care, Education, Government), or always map onto the existing ones?
3. Are there countries besides the UAE you spend in regularly (for which brands to import)?
4. ~~Is the AI step wanted at all?~~ **Answered:** offline first; AI solves what offline can't (see 7.8).
