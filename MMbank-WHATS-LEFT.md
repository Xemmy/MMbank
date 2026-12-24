# MMbank — what is left (after 0.203.3, 24 Dec 2026)

Sources: Parts J, L and M of `MMbank-IMPROVEMENT-PLAN.md`, the working notes in `CLAUDE.md`, and the "Not covered by CI" lists in `MMbank-FEATURE-LOG.md`.

## 1. In flight

- Part M (every screen drawn and checked): 0.185.0 fixes what was broken (the + on Accounts, Home opening scrolled, Activity's summary, the pace gauge, bar chart labels, loan payments planned twice, alert and widget taps on a cold start) and is green (CI run 51253157127), dev APK published. 0.185.1 (Light mode on every screen, visible buttons and chips, one look for cards and progress bars, forms that end above the keyboard, the same percentages everywhere, smaller faults) is green (CI run 51262513880), dev APK published. 0.185.2 (Arabic reads in the right order, one way to write a date, each currency on its own line in Splits) is green (CI run 51273596860), dev APK published. 0.186.0 (Activity and Accounts easier to use) is green (CI run 51286841887), dev APK published. 0.187.0 (the Plan tools, and payments no longer counted twice in subscriptions, bills and Pay Later) is green (CI runs 51300616751 and 51300624615), dev APK published. 0.188.0 (one "Paid" action on Bills, Pay Later and Upcoming, and Pay Later by purchase) is green (CI runs 51305085387 and 51305101961), dev APK published. 0.189.0 (a page for each subscription with "It ended", and any repeating bill marking itself paid) is green (CI runs 51310500188 and 51310513449), dev APK published. 0.190.0 (one look, simpler Settings, a useful Search) is green (CI runs 51315805563 and 51315814615), dev APK published. 0.191.0 (every screen's own text in Arabic, large text on a small phone, a rule editor that asks before losing work) is green (CI runs 51320483851 and 51320492564), dev APK published. 0.192.0 (the text worded outside the screens, in both languages: Part L11 done) is green (CI runs 51344244791 and 51344258070), dev APK published. 0.192.1 and 0.192.2 (payments, receipts, transfers and refunds that were read wrongly) are green (CI runs 51347434031 / 51347442400 and 51349586837 / 51349597731), dev APK published. 0.193.0 (pop-ups and forms) is green (CI runs 51384425324 and 51384439449), dev APK published. 0.193.1 (forms make room for the keyboard) is green (CI runs 51389306757 and 51389321007), dev APK published. 0.194.0 (quick with years of history, a build Android can optimise, imports with progress) is green (CI runs 51399548796 and 51399558417), dev APK published. 0.194.1 (answers appear where you can see them) is green (CI runs 51400853599 and 51400867485), dev APK published. 0.195.0 (Pay Later: move the later payments too) is green (CI runs 51405065538 and 51405074121), dev APK published. 0.196.0 (every action finishes, and a failure says so) is green (CI runs 51409251853 and 51409268226), dev APK published. 0.197.0 (pick a currency instead of typing its code, rates that update by themselves) is green (CI runs 51414721670 and 51414730167), dev APK published. 0.198.0 (you see what you saved, and the + steps aside) is green (CI runs 51418584618 and 51418596118), dev APK published. 0.199.0 (forms keep what you typed, Arabic counts) is green (CI runs 51423849033 and 51423867270), dev APK published. 0.199.1 (large amounts and long names stay readable, clearer TalkBack) is green (CI runs 51427936067 and 51427943876), dev APK published. 0.199.2 (the currency list no longer closes the app) is green (CI runs 51430181365 and 51430194952), dev APK published. 0.199.3 (the first of the month, New Year and payday) is green (CI runs 51433690949 and 51433701821), dev APK published. 0.200.0 (readable widgets that open what they show, one daily budget) is green (CI runs 51440318824 and 51440326929), dev APK published. 0.201.0 (reminders in the morning, for every kind of payment) is green (CI runs 51532056744 and 51532062893), dev APK published. 0.201.1 (pages come back as you left them) is green (CI runs 51537768266 and 51537775855), dev APK published. 0.201.2 (payments in any currency, three decimals kept) is green (CI runs 51539974550 and 51539979284), dev APK published. 0.201.3 (messages read more reliably: no adverts, reminders or limits saved as payments, refunds as money in, more wordings) is green (CI runs 51545792119 and 51545800274), dev APK published. 0.201.4 (setting up never ends in a tap that does nothing) is green (CI runs 51548114964 and 51548121163), dev APK published. 0.202.0 (Demo mode shows only sample data, a typed payment lands in the right category, Home always opens at its top) is green (CI runs 51557305782 and 51557315495), dev APK published. 0.202.1 (error messages that say what to do, sample accounts leave no trace) is green (CI runs 51577401542 and 51577408382), dev APK published. 0.203.0 (an automatic backup that fails says so) is green (CI runs 51579469087 and 51579476269), dev APK published. 0.203.1 (no cut-off names and hints on a small phone) is green (CI runs 51581340584 and 51581348600), dev APK published. 0.203.2 (long names get a third line) is green (CI runs 51582465891 and 51582476326), dev APK published. 0.203.3 (several backups in one day keep the older weeks) is waiting for its CI runs. Still English in Arabic, on purpose: exported files, the capture log, stored notes, the built-in category names, and the questions the Copilot understands.
- Part L (fewer taps, tidier screens, bug fixes): 0.180.0 (Hide balances on every screen, Rewards top bar, translated tab names) is green (CI run 50660654763). 0.181.0 (edit category, account and person on the detail sheet with Undo, the sheet from Home and Search, the remembered account, Cards due / onboarding / account tap) is green (CI run 50663792845). 0.182.0 (the opt-in new-payment alert with category buttons) is green (CI run 50664407030). 0.183.0 (Insights without the Plan tools, Plan hub sections, Settings without one-row groups) is green (CI run 50665065068). 0.184.0 (the Accounts screens in Arabic, the `say` key test and the English-text ratchet) is green after two build fixes (CI run 50668504048). 0.184.1 (Home, Insights and Activity in Arabic, translated kind and source names, ratchet 226) is green (CI run 50669110270), dev APK published. 0.184.2 (bug fixes: Arabic-keyboard digits in every typed number, the subscription "1,250" amount, number prefills, and SMS figures masked with Hide balances) is green (CI run 50706696421), dev APK published. 0.184.3 (AI-suggested rules fit the next SMS of the same kind; the AI's quoted or Arabic-digit amounts are kept) is green (CI run 50709763312), dev APK published. 0.184.4 (a purchase SMS ending "Never share your OTP" is recorded instead of skipped as a code) is green (CI run 51034003725), dev APK published.
- 0.166.0 ("Always file cafés here" on the detail sheet and the shop-list count on Data health) is green (CI run 50573646866). 0.165.1 (monthly close counts this month's own unpaid bill after a late payment of last month's) is green (CI run 50559135300) and 0.165.0 (Hide balances masks "Edit categories" and the Insights budget card) is green (CI run 50558527286). 0.164.0 (shop-type rules and correction feedback) is green (CI run 50547061121), dev APK published. 0.163.0 (AI fallback for categories, 150 more shops, and the sorting coverage report) is green (CI run 50529188819), dev APK published. 0.162.0 (sort the backlog by shop) is green (CI run 50512287450). 0.161.0 (shop list and automatic categories, section 7 steps 1–4 and 5) is green (CI run 50510338870), dev APK published. 0.160.0 (the coverage report) was skipped for now.

## 2. Small known gaps

None known. The message-text gap (the payment sheet's "Message" row showed the bank's printed balance with Hide balances on) is fixed in 0.184.2, along with every other screen that shows the SMS. The two gaps listed here after 0.164.0 (Hide balances on "Edit categories" and the Insights budget card, and the late-payment case in `MonthlyClose.billsOpen`) are fixed in 0.165.0 and 0.165.1.

## 3. Larger items, not taken up

- Scheduled automatic backups (#67): delivered in 0.169.0.
- SMS inbox import (#11): delivered in 0.170.0 as a button in Import messages; an onboarding prompt for it is not added.
- Move from the legacy SQLCipher artifact to `net.zetetic:sqlcipher-android` (16 KB page-size devices).
- Move UI text into string resources, then an Arabic translation and an RTL pass: groundwork in 0.171.0 (language list, first strings, the parity test), Settings screens in 0.172.0, the busiest 15 screens in 0.173.0; the rest of the plain texts, every text with values in it (needs format strings and plurals), notifications and widgets still to move, one screen family per release, then the RTL pass.

## 4. Subscriptions, bills and Pay Later: not done

- Per-account FX tolerance: done in 0.179.0.
- Scan after a bulk SMS import: done in 0.170.0.
- A subscription page with "It ended", any bill marking itself paid: done in 0.189.0.
- Tamara and other Pay Later providers: only if the user uses them (needs a real SMS).
- du's receipt: five likely wordings (three English receipts, one Arabic, the bank's own SMS) are read and mark the bill paid since 0.192.1. The user's real SMS is still to be compared.

## 5. Device checks CI cannot do

CI proves logic and that the APK builds. It does not show rendering, navigation, notifications or permissions. Check these on the dev APK:

- **0.203.0**: Settings → Backup & restore: type a password twice, choose a folder and switch on "Back up every week". It says "Backup saved" at once and the file is in the folder. Then delete that folder and tap "Back up now": the page says why it failed.
- **0.202.0**: Settings → Demo mode, on: every page shows sample data only, and Backup, Import and Merchant renames say they are hidden. Add a bill or a goal there, then turn Demo mode off: your own subscriptions, bills, goals, monthly budget and people are exactly as before, and the sample ones are gone. Use Quick add for a shop you once filed yourself: it says "Saved under" that category.
- **0.201.3**: read the inbox again (Settings → Import & ignore messages → Import from my SMS inbox; the last 90 days) and look through what it finds: only real payments, with a clean shop name and the right card. Messages already saved are skipped, so an old row that was read wrongly (an advert, a refund saved as spending) stays until you delete or correct it.
- **0.201.2**: if you paid abroad or sent money home, read the inbox again (Settings → Import & ignore messages → Import from my SMS inbox; the last 90 days): payments that were missed before are found. A payment in another currency shows its own code and counts in dirhams. News that somebody received your transfer adds no income; delete such an old row if there is one.
- **0.201.1**: in Activity choose a filter and search for a shop, or go back two months in the Monthly report; use a few heavy apps (camera, a game) and come back: the page is as you left it. Without heavy apps: phone settings → Developer options → "Don't keep activities" does the same each time you leave the app (switch it off afterwards).
- **0.201.0**: Settings → Notifications: turn on "Bills and payments due" and "Subscription renewals". What is due within three days shows at once in the daytime; from the next day it comes at about 9 in the morning, never at night. Tap a card's, a Pay Later payment's or a subscription's reminder: its own page opens. Mark a reminded bill paid: its reminder disappears. The first morning after the update may repeat one reminder; reminders the old version left in the list can be swiped away.
- **0.200.0**: long-press the home screen → Widgets → MMbank, and add Daily budget, Net worth, Spending and Budgets. Make each one small, then large: nothing is cut. Tap Budgets and Spending: that page opens. Start a new bill, type a name, go to the home screen and tap a widget: Back returns to the form with what you typed. Change the theme or the monthly budget and leave the app: the widgets follow within seconds. An update keeps the widgets already placed; if one still looks old, open the app once.
- **0.199.3**: leave the app open in the evening and open it again the next morning: "Today" and "due in … days" are the new day's. On 1 January: find "Monthly close" in Search; its report step opens December's report. On Home, "Safe to spend until payday" names the day your salary really comes.
- **0.199.2**: open Settings → Preferences → Main currency and scroll the list to the very end: it stays open.
- **0.199.1**: a page with a long name (a Pay Later purchase, a shop) shows it whole, on two lines if needed. With TalkBack on, an account reads "… dirhams", not "transferred … dirhams".
- **0.199.0**: start a new bill, type a name and an amount, then use a few heavy apps (camera, a game) and come back: the form is open with what you typed. With the app in Arabic: "خلال يومين", "خلال 7 أيام", "خلال 11 يومًا" on Upcoming, Bills and Subscriptions, and "26 شهرًا" the right way round on Home.
- **0.198.0**: add an account, a bill and a goal: the list goes to the new one and it lights up. Scroll down Activity, Accounts or Bills: the + steps aside, and scrolling up brings it back.
- **0.197.0**: Settings → Currency & preferences: the main currency is the right one, and the line under it says from when the rates are. A new payment → Currency: yours is at the top; search a country, pick, save. With something in another currency, open the app the next day: the date of the rates has moved by itself. An account or payment whose currency was mistyped before: open it and pick the right one.
- **0.196.0**: Settings → Backup: save a backup, then restore it with a wrong password (it says the password is wrong and nothing was changed) and with the right one, leaving the page at once: a message says when it is done. Switch Demo on and leave the page: it is on.
- **0.195.0**: Pay Later → a purchase → ⋮ on a payment → Change date: pick a day, "Move them too", check the later dates, then Undo.
- **0.194.0**: the update installs over the old version with everything still there. Subscriptions opens without a freeze; typing in Activity's search never loses a letter; a tapped payment opens at once. Settings → Import messages: paste a few messages, tap Import and leave the page: a message says how many were added. Scrolling should feel smoother after the phone has charged overnight.
- **0.194.1**: with the keyboard open, Import messages and Compare with a bank statement close it and show the result.
- **0.193.0**: Accounts → ⋮ on a credit card → Edit details: the form scrolls smoothly and stays still; type something, touch beside it (it stays open), then turn the phone (what you typed is still there); Save. With the keyboard open, the field you type in and the Save button are both above the keys (0.193.1). Add an account → Credit card: type what you owe as a plain number; the card shows it below zero. On a number field the number pad opens, and its key says Next or Done. Splits: new group, add a friend (ticked at once); a new expense with Percentages says what is missing until they add up to 100. Activity: delete a payment that came from a message: one Delete button and a choice about later messages. Pay Later: "How many payments?". Labels: + and ⋮. Money coach: on a card with three buttons, none is cut.
- **0.190.0**: Settings: each line says how the page is really set; block MMbank's notifications in Android and open Settings → Notifications: one notice, gone after allowing them again. Turn AI parsing on: the server fields appear and keep what you type. Search: the newest payments show before typing; type a shop's name, an amount and "backup". Analytics: the calendar's days sit under the right weekday. Cash flow: tap a line under "Received from": Activity shows those payments.
- **0.192.1**: when the next du, DEWA or Tabby message arrives, the payment carries the name, the right account, and is spending, not income; the bill or purchase is marked paid once.
- **0.192.0**: in Arabic, ask the Copilot one of its suggested questions: the answer is in Arabic. Home's first steps, Data health, an account's history, Integrity check and Customize Home read in Arabic. In English nothing should read differently.
- **0.191.0**: with the phone's text size at its largest, the five tab names stay whole. Settings → Parsing rules → open a rule, change it and go back: it asks before throwing the change away; paste a message in the tester before naming the rule. Categories & people: tap a row to edit it, ⋮ for the rest. In Arabic: the lock screen, Settings pages, Monthly report and Money coach.
- **0.189.0**: the app opens after the update with every subscription and bill still there. Subscriptions: open one, check its charges, tap "It ended" and Undo; end one you really cancelled and check that the monthly total drops and Upcoming no longer lists it. Rename one: next month's charge still joins it. "Not a subscription": it stays away after a new check. Bills: mark the rent paid with its payment from Activity; next month's payment marks it paid by itself, and the bill's form shows who it is paid to.
- **0.188.0**: Bills: tap Paid on a bill whose payment is already in Activity: that payment is in the list; choose it, and nothing new appears in Activity. Undo puts the due date back. Choose "Record the payment", change the date and save: the bill is paid on that date. Pay Later: one card per purchase with the right "left" amount; Paid → "Just mark it paid", then let Tabby's SMS arrive: it goes to the same payment, not the next one. Upcoming: tap a Pay Later row (its purchase opens) and a card row (its history opens); the circle asks the same question as "Paid".
- **0.187.0**: tap Pay on a Pay Later payment, then let the bank's SMS arrive: one payment in Activity, not two. Type a payment by hand, then let its SMS arrive: Activity offers "1 payment recorded twice"; merge it and check the account balance. Remove a found subscription, scan again: it stays away. Subscriptions: anything under "Did this stop?" really has stopped. Upcoming: no service listed twice; the 7-day total equals the Plan tab's line. Bills: edit one, pick a date, Mark paid, Undo. Rewards opens with your usual spending filled in.
- **0.186.0**: Activity: swipe a row both ways (the words "Exclude" and "Change category" show, the row stays), long-press to select, set This month and Last month under the time chip and compare the card's caption, search for nonsense and tap "Clear filters"; open a payment and set a note and labels; scroll down any tab and tap its icon again (back to the top). Home: "See all" beside Recent activity, also with one account selected. Accounts: ⋮ on a card (edit, adjust, archive, delete), a loan shows what is still owed. With TalkBack, a row reads as one sentence and offers its actions.
- **0.185.2**: with the app in Arabic, open Home, Activity, an account's history, Upcoming, Pay Later, Insights and the monthly report: dates read "23 ديسمبر 2026، 10:05", amounts keep their sign and the Dirham symbol on the left of the digits, English shop names don't swallow the date beside them, and full stops sit at the end of the sentence. Alerts and widgets the same. In English, every date has the day first. A split group with dollar and dirham expenses shows two lines in the Splits list.
- **0.185.1**: Settings → Appearance → Light, then open Activity, Accounts, an account's history, a merchant, the monthly report, the debt planner and Categories: light pages with dark text and the background you chose; the same in the other palette. Off switches, buttons and chips have a clear outline. In a new payment, a bill, a goal, a rule and a Pay Later plan, tap the last field: Save can be reached with the keyboard open. The launcher's quick-add sheet stays above the keyboard. The last row of Bills, Goals and Rules can be scrolled clear of the +. A category has the same % in Analytics, Spending and the monthly report. With large text on a small phone, "Accounts" in the bottom bar is whole.
- **0.185.0**: on Accounts, + opens the new-account form; Home opens at its first card after a cold start; Activity's card shows Spent / Received / Net for the chosen dates and "This month's budget" for this month whatever the filter, and a budget set from "Set a monthly budget" shows as soon as you go back; Analytics says "Budget used up" once the month's budget is gone; Cash flow and Spending bars have readable day labels; a loan's instalment is listed once in Upcoming and no "Loan payment" is left in Subscriptions; tapping an alert or a widget after the app was closed opens the right screen.
- **0.184.4**: a bank purchase SMS that ends with a safety footer ("Never share your OTP/PIN with anyone", "… will never ask for your OTP", "لا تشارك رمز التحقق") is recorded in Activity with its amount; a real one-time code SMS with the same footer is still not recorded.
- **0.184.3**: with AI parsing on, let a bank SMS that no rule reads reach the AI, then open Rules → Suggested rules: the suggestion's "Test against history" counts earlier SMS of the same kind, not only the one it came from. Approve it, and the next SMS of that kind (new amount, shop, date and balance) is captured at once, without waiting for the AI. Two SMS of the same kind arriving before you approve give one suggestion, not two.
- **0.184.2**: with Hide balances on, the SMS text on Activity rows, a payment's sheet (Message row), the editor, the Review card, capture duplicates and the subscription "Add charges" picker shows dots for amounts and balances, while card endings, dates and references stay readable; turning it off shows the full text again. On an Arabic keyboard, type "١٢٫٥" as an amount (monthly budget, a new bill, a new goal, a category cap), "٢٥" as a payday or statement day and "٧٫٥٪" as an FX tolerance: each saves as 12.5 / 25 / 7.5. A new subscription of "1,250" saves as 1,250. Editing a goal with a target like 1,500.50 keeps the .50.
- **0.184.1**: with the app in Arabic, open Home (net worth, setup and capture cards, Recent activity, Cards due), Insights (each insight sentence with an amount reads in order, the goal ETA line), Cash flow and Spending detail (chart names), Activity (the filter chips, More filters, the hero card), a payment's sheet (the Type row shows the Arabic kind) and the editor (kind and account pickers, the kind hint): no English left except currency codes, month names and stored notes.
- **0.184.0**: with the app in Arabic, open Accounts, an account's form (add and edit, including a wrong value to see the error), its history, the debt planner, quick add (+) and, if shown, the unknown-account card: no English left except the paste example's field lines; long Arabic lines wrap cleanly.
- **0.183.0**: Insights has no Plan-tool rows, only "Plan tools", which opens the Plan tab with the bar on Plan; a customised Insights layout keeps its order after the update; the Plan hub shows Upcoming, then "Money going out" and "Saving and sharing"; Settings shows five groups (Capture, Money, App, Data & connections, About); check the headings in Arabic.
- **0.182.0**: turn on Settings → Notifications → New payment alerts, then get a bank SMS for a shop with no rule: the alert shows the amount and up to two category buttons; a button asks for the unlock on a locked phone, files the row and its shop's rule, and the alert goes away; "More…" opens the Review list; with Hide balances on the title has no amount.
- **0.181.0**: tap a Home row, change its category on the sheet, Undo it, change it again and close: the merchant's other rows follow only after the close; account and person menus; a Search payment opens its sheet; add two manual payments (the second starts on the first's account); Cards due, the onboarding "Do this" and an account card tap.
- **0.180.0**: with Hide balances on, no figures on Activity, a payment's sheet, Goals, Splits, Rewards, Merchant, Debt planner and Pay Later; Rewards has a back arrow; tab names in Arabic.
- **0.159.2**: the masked Budgets screen, the switch updating it live, the empty bars, TalkBack skipping the bars, the hint button filling the field.
- **0.159.1**: tapping the Uncategorized share and the "Category: Uncategorized" chip; Copilot's "See transactions"; clearing the chip; that Activity's list adds up to the Spending page figure.
- **0.159.0**: the "No category" line on Budgets (placement, tap to the Uncategorized queue, masking) and the Labels caption.

Dev APK: https://github.com/xemmy/mmbank/releases/download/dev-claude-mmbank-local-ai-parsing-4cfi14/MMbank-dev.apk

## 6. Not planned

Everything from the pasted v37→v40 proposal (migration drafts, PeriodWindow spec, Part F checklists, ISO-week handling) was already shipped in 0.109–0.121 or does not apply.

## 7. Plan: smarter automatic categories from a shop list (0.161.0 built: taxonomy, about 400 brands, cleaner, matcher, DIRECTORY source; the rest not started)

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
