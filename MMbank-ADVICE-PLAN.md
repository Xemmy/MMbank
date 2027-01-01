# MMbank — Money coach: advice from your own data

**Status:** slice 1 (0.149.0) built, awaiting a device check; slices 2-5 planned. Tracker rows: `MMbank-IMPROVEMENT-PLAN.md`, Part H.

## 1. Why

MMbank already *describes* money: Smart insights, the weekly "what changed" digest, the unusual-charge radar,
savings rate and cash runway, safe-to-spend, goals, the avalanche-vs-snowball planner, card status, the integrity
check and the offline Copilot. It never says **what to do next, why (with your numbers), and how far the data can
be trusted**. The Money coach adds that layer, on the phone, with no model and no network.

Gaps found in the code before designing it:

- Home "Cash runway" divides by `fixedMonthlyExpenses`, a setting with no screen, so it always shows "—". The manual
  payday (`paycheckDayOfMonth`) has no screen either.
- `computeFinancialHealth` reserves only subscriptions and hand-entered bills before payday. Card statement dues,
  Pay Later and loan instalments are not reserved, so safe-to-spend reads too high.
- Categories have no needs/wants notion, so there is no "essential spend" to size an emergency fund from.
- Nothing combines data quality (uncategorised share, rows in no account, capture health, history length) into a
  confidence level.
- No debt-to-income measure; card advice is display-only; the early-settlement note ignores the AED 10,000 cap.

## 2. Principles

1. **Your numbers, shown.** Every card says what it is based on and how it was worked out ("How we worked this out").
2. **Say how sure we are.** A data-confidence level (high / medium / low) qualifies every card; with low confidence the
   first card is "fix the data", not advice built on sand.
3. **Few, specific, dismissible.** At most 8 cards, ranked, each with one action, "Not now" (30 days) and "Not for me".
   Nudges work modestly and best when targeted, so no wall of tips.
4. **No false precision.** A health check of eight indicators in four pillars ("5 of 8 healthy"), never a 0-100 score.
5. **Never overwrite what you chose.** Your category kinds, caps and profile answers always win over defaults.
6. **On the phone.** Deterministic rules; the profile and dismissals stay local and ride in the encrypted backup.
7. **Not regulated advice.** Cards are guidance from your own ledger, not a recommendation of any product.

## 3. Research that shaped it

| Finding | Used for |
|---|---|
| Financial Health Network framework: 8 indicators in 4 pillars (Spend, Save, Borrow, Plan & Protect), bands Healthy / Coping / Vulnerable. Software use needs a licence. | Our own indicators on the same pillars; the name is never used. |
| Central Bank of the UAE: total loan deductions capped at 50% of gross income (debt-burden ratio). Banks commonly count ~5% of each card *limit* as a monthly obligation even at zero balance (bank practice, not a rule). | DBR indicator; "closing an unused card frees borrowing room". |
| UAE card interest is typically 2-4% a month; with a ~5% minimum, AED 10,000 takes ~9 years and costs over AED 22,000. | Card-due and minimum-payment-trap cards (typical rate is labelled as typical when the card's APR is unknown). |
| BNPL is regulated short-term credit with no interest (CBUAE 2023). | Pay Later counted as an obligation, never as interest. |
| Early settlement fee: at most 1% of the outstanding balance, capped at AED 10,000 (CBUAE loan rules; some bank schedules differ by loan type). | Slice 2 early-settlement maths. |
| Gratuity: 21 days of basic pay per year for years 1-5, 30 after; ILOE unemployment cover up to 3 months; visa grace 30-180 days (sources disagree). | Emergency-fund target: ~6 months when the visa is tied to the job. |
| Rent in 1-4 cheques, school fees per term; rent ~30% and essentials ~50% of income; emergency fund 3-6 months of essentials. | Needs/wants split; sinking funds (slice 3); fund target. |
| Avalanche costs least interest; snowball finishes more often (Gal & McShane 2012, ~6,000 debtors). | Show both with the AED difference. |
| An alert when daily spend passes twice the person's own 12-month daily average cut shopping spend (NYU field study); setting a goal raises the savings rate (Gargano & Rossi); effects are modest. | Few, targeted nudges (slice 5). |
| Median + MAD baselines resist outliers (already used per merchant). | Median-based monthly baselines. |
| Competing apps: balance projection (Monarch, Simplifi), safe-to-spend (PocketGuard), a "To review" inbox that trains categorisation (Copilot Money). | Slices 3-4. |

Sources:
- [FinHealth Score methodology (Financial Health Network)](https://finhealthnetwork.org/tools/financial-health-score/finhealth-score-methodology/) and [2026 update](https://finhealthnetwork.org/research/from-insight-to-impact-the-next-phase-of-financial-health-measurement/)
- [CBUAE rulebook: loans to individuals / debt burden](https://rulebook.centralbank.ae/node/2856) · [debt burden explained (The National)](https://thenationalnews.com/business/money/2024/11/02/how-a-high-debt-burden-ratio-in-the-uae-can-land-you-in-financial-trouble)
- [Card minimum payments and interest (Khaleej Times)](https://www.khaleejtimes.com/uae-credit-card-warning-why-a-dh10000-balance-becomes-dh22000) · [5%-of-limit practice in DBR](https://www.paisabazaar.ae/credit-cards/articles/debt-burden-ratio-in-uae/)
- [CBUAE short-term credit / BNPL framework](https://www.centralbank.ae/media/izlhi5rb/cbuae-introduces-framework-for-the-regulation-of-short-term-credit-facilities_en.pdf)
- [CBUAE early settlement fee (1% / AED 10,000)](https://cbuae.thomsonreuters.com/en/entiresection/4066)
- [End-of-service benefits (u.ae)](https://u.ae/en/information-and-services/jobs/employment-in-the-private-sector/end-of-service-benefits-for-employees-in-the-private-sector) · [Job loss rights and ILOE (Gulf News)](https://gulfnews.com/living-in-uae/ask-us/lost-your-job-in-the-uae-here-are-your-essential-legal-rights-and-entitlements-1.500495384)
- [UAE budgeting tips: rent cheques, school fees, sinking funds (Gulf News)](https://gulfnews.com/your-money/how-uae-families-can-save-more-without-feeling-the-pinch-12-budgeting-and-saving-tips-that-work-1.500584921)
- [Snowball vs avalanche (Kellogg)](https://www.kellogg.northwestern.edu/news/blog/2012/08/07/the-snowball-approach-to-debt/) · [NBER working paper 20125](https://www.nber.org/system/files/working_papers/w20125/w20125.pdf)
- [Overspending alerts and fintech nudges (NYU Stern)](https://www.stern.nyu.edu/experience-stern/about/departments-centers-initiatives/centers-of-research/fubon-center-technology-business-and-innovation/research/research-papers/doctoral-fellow-research/fintech-nudges) · [Tailored savings emails (Wharton)](https://knowledge.wharton.upenn.edu/article/can-reminders-help-you-save-more-money/)
- [Copilot Money: To Review and recurrings](https://help.copilot.money/en/articles/3783499-optimizing-recurrings)

Several figures come from secondary reporting; the Central Bank rulebook is the authority and is checked before any
threshold is treated as a rule rather than a rule of thumb.

## 4. Slice 1 (0.149.0): "Your next step"

**Pure domain (`domain/advice/`):** `SpendKind` + resolver (explicit > parent > name default), `MoneyBaselines`
(median monthly income / spend / need / want over the last complete months), `CommittedOutflows` (monthly commitments
and money due before payday, including card dues, Pay Later and loan instalments), `DataConfidence`, `AdviceProfile`,
`HealthCheck` (4 pillars × 2 indicators), `AdviceRules` + `AdviceEngine` (rank by tier then yearly impact, snooze /
dismiss), `AdviceWording`.

**Health check (our own, FinHealth-shaped):**

| Pillar | Indicator | Healthy | Coping | Vulnerable |
|---|---|---|---|---|
| Spend | Median savings rate | ≥ 10% | 0-10% | < 0% |
| Spend | Paid on time | nothing overdue | n/a | a card, bill or Pay Later overdue |
| Save | Emergency months (liquid ÷ median needs) vs your target | ≥ target | ≥ 1 | < 1 |
| Save | Months with a surplus, of the last 6 | ≥ 4 | 2-3 | ≤ 1 |
| Borrow | Debt burden = (loan instalments + 5% of card limits + monthly Pay Later) ÷ median income | < 30% | 30-50% | ≥ 50% |
| Borrow | Cards | statements paid in full | a revolving balance under a month of income | larger |
| Plan | Next 30 days covered (liquid vs commitments + needs) | covered | commitments only | not covered |
| Plan | Goal | active goal with positive pace | behind | none |

**Emergency-fund target:** start at 3 months; +3 if the visa is tied to the job or unknown; +2 with dependents; +2 for
variable income; clamped to 3-12 (all unknown → 6). Your own number overrides it.

**Rules (highest tier first):** fix the data (low confidence only) · pay the card statement in full by its due date ·
cash short before payday · emergency fund (stage 1: one month of needs; stage 2: reach the target) · high-interest debt
(avalanche vs snowball, AED saved) · debt burden (unused cards that eat borrowing room) · pay yourself first on payday
· a want category creeping up (needs both a 25% rise *and* AED 200 a month).

**Where:** an Advice screen (Insights), a Home "Next best step" card and an Insights "Money coach" box (both movable
or hideable via Customize), and Settings → Money → Money profile (household, visa, income type, fund target, payday).

**Also fixed on the way:** safe-to-spend reserves card dues, Pay Later and loan instalments; runway falls back to your
median needs when the fixed-expenses setting is empty.

## 5. Later slices

- **Slice 2, debt & credit:** the minimum-payment trap ("at the minimum: N years, AED X interest"), card utilisation,
  BNPL stacking, early-settlement maths with the AED 10,000 cap, unused cards that use up borrowing room.
- **Slice 3, plan ahead:** sinking funds for rent cheques, school terms, insurance and car registration; a Copilot "Can I
  afford X?"; month-end balance projection with a band (backlog #42); income by source (#40).
- **Slice 4, data you can trust:** one Data-health page; a monthly close (review → reconcile → confirm recurring →
  report); learning accuracy ("auto-filed 90 · you changed 6"). ✅ Learning accuracy 0.155.0; Data-health page and
  monthly close 0.156.0 (`DataHealth`, `MonthlyClose`).
- **Slice 5, nudges:** the weekly digest carries the top advice; an opt-in alert when a day's spending passes twice your
  own average; a payday "pay yourself first" reminder; subscription load, fees paid, weekday patterns (#41).
  ✅ 0.157.0: digest top advice, big-spending-day alert, payday reminder, weekday pattern (`SpendAlert`,
  `PaydayReminder`, `WeekdayPattern`). Subscription load and fees paid are not built yet.
- **Later:** gratuity estimator (basic salary + start date), FX-fee analysis, cashback from real spend
  (`MMbank-CASHBACK-PLAN.md`), Arabic UI.

## 6. Data-management strategy the coach enforces

1. **Capture, then correct, then understand, then plan** (the weekly loop from Part B). Advice sits at the end, so it
   starts with the cheapest corrections: uncategorised rows (To review), rows in no account, a stopped listener.
2. **One definition of every number.** `LedgerMath` for spent/received; one baseline, one committed-outflow total, one
   reserve-before-payday: the Home card and the Advice screen read the same functions.
3. **Say what was left out.** Amounts that cannot be converted are skipped and counted, never read as zero.
4. **Needs and wants are yours.** Defaults come from the category name; you can set any category to Need or Want.
5. **Back up before trusting.** The backup age is part of data confidence; the profile and the new category field are in
   the encrypted backup.
