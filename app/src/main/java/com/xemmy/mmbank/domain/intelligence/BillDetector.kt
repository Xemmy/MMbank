package com.xemmy.mmbank.domain.intelligence

import com.xemmy.mmbank.domain.model.Bill
import com.xemmy.mmbank.domain.model.BillRecurrence
import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.parser.TextNormalizer
import com.xemmy.mmbank.util.Digits
import com.xemmy.mmbank.util.Remembered
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * Telecom and utility bills (du, e&, DEWA, ADDC...): the amount changes every
 * month, the user pays on whatever day suits them, and one provider can bill
 * two lines. The subscription radar clusters by amount and day rhythm, so it
 * can never fit these; this detector buckets payments by **calendar month**
 * instead and leaves the amount free.
 */
object BillDetector {

    private data class Provider(val key: String, val pattern: Regex)

    private fun provider(key: String, pattern: String) = Provider(key, Regex(pattern, RegexOption.IGNORE_CASE))

    private val PROVIDERS = listOf(
        provider("etisalat", "etisalat|(^|[^a-z])e&(\\s|$|[^a-z])|emirates telecommunications"),
        provider("du", "^du\\b|\\bdu\\s+(telecom|bill|postpaid|prepaid|home|mobile)|emirates integrated telecom|\\beitc\\b|du\\.ae"),
        provider("dewa", "\\bdewa\\b|dubai electricity"),
        provider("addc", "\\baddc\\b|\\btaqa\\b|abu dhabi distribution"),
        provider("aadc", "\\baadc\\b|al ain distribution"),
        provider("sewa", "\\bsewa\\b|sharjah electricity"),
        provider("fewa", "\\bfewa\\b|etihad water"),
        provider("empower", "\\bempower\\b"),
        provider("tabreed", "\\btabreed\\b|district cooling"),
        provider("lootah", "lootah"),
    )

    /** Carrier billing ("DU Google Payment") is an app-store purchase, not the phone bill. */
    private val CARRIER_BILLING = Regex("google|apple|itunes|play store|app store|netflix|osn|shahid", RegexOption.IGNORE_CASE)

    /** Canonical provider key ("etisalat", "du", "dewa"...) or null when [merchant] is not a known biller. */
    fun providerKey(merchant: String?): String? =
        if (merchant.isNullOrBlank()) null else providers.of(merchant).ifEmpty { null }

    /** The provider behind a name, "" for none. */
    private val providers = Remembered { merchant ->
        val name = merchant.trim()
        if (CARRIER_BILLING.containsMatchIn(name)) "" else PROVIDERS.firstOrNull { it.pattern.containsMatchIn(name) }?.key.orEmpty()
    }

    fun isBiller(merchant: String?): Boolean = providerKey(merchant) != null

    // Phone lines: UAE mobile "0551234567", "+971 55 123 4567", "00971551234567".
    private val MOBILE = Regex("(?<!\\d)(?:(?:\\+|00)?971[\\s-]?|0)(5\\d)[\\s-]?(\\d{3})[\\s-]?(\\d{4})(?!\\d)")

    // Fixed lines (home internet / TV): "04 123 4567", "+971 4 123 4567".
    private val LANDLINE = Regex("(?<!\\d)(?:(?:\\+|00)?971[\\s-]?|0)([234679])[\\s-]?(\\d{3})[\\s-]?(\\d{4})(?!\\d)")

    /**
     * A number introduced as the line, contract or customer number: "Contract no: 1234568899",
     * "Contract Account 2001234567", "for account 1.23456789", "mobile 551234567",
     * "رقم العقد 2001234567". Dots and dashes inside it are ignored. "account" alone is not
     * enough (it is the bank's own account in a deduction SMS), only "for/to [your] account",
     * "contract/customer/billing/service account" and the provider's own "du/e&/etisalat account".
     */
    private val SERVICE_NUMBER = Regex(
        "(?:\\b(?:contract|customer|billing|service)\\s+account|" +
            "\\b(?:for|to)\\s+(?:your\\s+)?(?:du\\s+|etisalat\\s+|e&\\s+)?account|" +
            "(?:\\bdu|etisalat|e&)\\s+account|" +
            "\\b(?:contract|customer|service|line|subscriber|premises?|mobile|landline|telephone|phone|msisdn)|" +
            "رقم\\s+(?:العقد|المشترك|الاشتراك|الخدمة|الخط|الهاتف|الجوال|المتحرك)(?:\\s+\\S+)?)" +
            "\\s*(?:no\\.?|number|id|#)?\\s*[:#.]?\\s*" +
            "(?<![\\dXx*•])(\\d(?:[.\\-]?\\d){4,19})(?![\\dXx*•])",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Last 4 digits of the phone line or service/contract number the SMS names, or null.
     * Masked card and bank account numbers ("card XXXX1234", "a/c ...") are never read.
     * Every way of writing one number gives the same 4 digits: "0551234567",
     * "+971 55 123 4567", "mobile 551234567" and Arabic-Indic digits all read "4567".
     */
    fun accountRef(rawMessage: String?): String? {
        val text = rawMessage?.let(TextNormalizer::normalize) ?: return null
        MOBILE.find(text)?.let { return it.groupValues[3] }
        SERVICE_NUMBER.findAll(text)
            .map { it.groupValues[1] }
            .firstOrNull { !AMOUNT_SHAPE.matches(it) && !SERVICE_HOTLINE.matches(Digits.only(it)) }
            ?.let { return Digits.only(it).takeLast(4) }
        return LANDLINE.find(text)?.groupValues?.get(3)
    }

    /** "line 150.00" is an amount, not a line number. */
    private val AMOUNT_SHAPE = Regex("\\d{1,9}\\.\\d{1,2}")

    /** UAE toll-free / service hotlines in footers ("customer service 600522222"), never a line. */
    private val SERVICE_HOTLINE = Regex("(?:600|800)\\d{2,6}")

    /** The line a payment was for: stored on the row (merged receipt) or read from its own SMS. */
    fun lineOf(tx: Transaction): String? = tx.billRef ?: accountRef(tx.rawMessage)

    private val BILL_WORDING = Regex("\\bbill\\b|invoice|postpaid", RegexOption.IGNORE_CASE)

    data class DetectedBill(
        val providerKey: String,
        val displayName: String,
        val accountRef: String?,
        val currencyCode: String,
        /** Median of the monthly totals. */
        val typicalAmount: BigDecimal,
        val minAmount: BigDecimal,
        val maxAmount: BigDecimal,
        /** Median number of payments in a month that had any (2 = two lines without a line number in the SMS). */
        val paymentsPerMonth: Int,
        /** Median day of the month of the first payment each month. */
        val typicalDay: Int,
        val lastPaidMillis: Long,
    ) {
        /** Identity used to match a suggestion to a tracked bill or a "Not a bill" choice. */
        val id: String get() = "$providerKey|${currencyCode.uppercase()}|${accountRef.orEmpty()}"
    }

    /**
     * Recurring bills: a provider (and line, when the SMS names one) paid in at least
     * 3 of the last 4 calendar months, or 2 consecutive months when the SMS says "bill".
     */
    fun detect(
        transactions: List<Transaction>,
        today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(),
        /** Payments recorded twice (bank SMS + provider receipt): each counts once, under the receipt's line number. */
        duplicates: List<BillDuplicateFinder.Duplicate> = BillDuplicateFinder.pairs(transactions),
    ): List<DetectedBill> {
        val window = (0L..3L).map { YearMonth.from(today).minusMonths(it) }.toSet()
        val dropped = duplicates.map { it.remove.id }.toSet()
        val refFor = duplicates.associate { it.keep.id to it.ref }
        return transactions
            .asSequence()
            .filter { it.kind == TransactionKind.SPEND && !it.excludeFromStats && it.direction == TransactionDirection.DEBIT }
            .filter { it.id !in dropped }
            .mapNotNull { tx -> providerKey(tx.merchant)?.let { key -> key to tx } }
            .groupBy({ (key, tx) -> Triple(key, tx.currencyCode.uppercase(), refFor[tx.id] ?: lineOf(tx)) }, { it.second })
            .mapNotNull { (group, txs) -> build(group.first, group.second, group.third, txs, window, zone) }
            .sortedWith(compareBy({ it.displayName.lowercase() }, { it.accountRef.orEmpty() }))
    }

    private fun build(
        key: String,
        currency: String,
        ref: String?,
        txs: List<Transaction>,
        window: Set<YearMonth>,
        zone: ZoneId,
    ): DetectedBill? {
        fun month(tx: Transaction) = YearMonth.from(Instant.ofEpochMilli(tx.timestampMillis).atZone(zone))
        val byMonth = txs.groupBy(::month)
        val recent = byMonth.keys.filter { it in window }.sorted()
        val hinted = txs.any { it.rawMessage?.let(BILL_WORDING::containsMatchIn) == true }
        val consecutive = recent.zipWithNext().any { (a, b) -> a.plusMonths(1) == b }
        val enough = recent.size >= 3 || (hinted && recent.size >= 2 && consecutive)
        if (!enough) return null

        val totals = byMonth.values.map { list -> list.fold(BigDecimal.ZERO) { acc, t -> acc + t.amount } }
        val firstDays = byMonth.values.map { list ->
            Instant.ofEpochMilli(list.minOf { it.timestampMillis }).atZone(zone).dayOfMonth
        }
        val latest = txs.maxBy { it.timestampMillis }
        return DetectedBill(
            providerKey = key,
            displayName = latest.merchant!!.trim(),
            accountRef = ref,
            currencyCode = currency,
            typicalAmount = median(totals).setScale(2, RoundingMode.HALF_UP),
            minAmount = totals.min().setScale(2, RoundingMode.HALF_UP),
            maxAmount = totals.max().setScale(2, RoundingMode.HALF_UP),
            paymentsPerMonth = medianInt(byMonth.values.map { it.size }),
            typicalDay = medianInt(firstDays),
            lastPaidMillis = latest.timestampMillis,
        )
    }

    private fun median(values: List<BigDecimal>): BigDecimal {
        val s = values.sorted()
        return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]).divide(BigDecimal(2), 2, RoundingMode.HALF_UP)
    }

    /** Lower median, so "1 or 2 payments" reads as the smaller, safer number. */
    private fun medianInt(values: List<Int>): Int = values.sorted()[(values.size - 1) / 2]

    /** A monthly bill from a suggestion: due on its usual day, the first such date after the last payment that is not past. */
    fun toBill(detected: DetectedBill, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Bill {
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val lastPaid = Instant.ofEpochMilli(detected.lastPaidMillis).atZone(zone).toLocalDate()
        fun dueIn(ym: YearMonth) = ym.atDay(minOf(detected.typicalDay, ym.lengthOfMonth()))
        var month = YearMonth.from(lastPaid).plusMonths(1)
        while (dueIn(month).isBefore(today)) month = month.plusMonths(1)
        val name = detected.displayName + (detected.accountRef?.let { " ·$it" } ?: "")
        return Bill(
            name = name,
            amount = detected.typicalAmount,
            currencyCode = detected.currencyCode,
            recurrence = BillRecurrence.MONTHLY,
            nextDueDateMillis = dueIn(month).atStartOfDay(zone).toInstant().toEpochMilli(),
            createdAt = nowMillis,
            dueDayAnchor = detected.typicalDay,
            providerKey = detected.providerKey,
            accountRef = detected.accountRef,
            lastPaidMillis = detected.lastPaidMillis,
        )
    }

    /** True when [bill] already tracks [detected] (same provider and line). */
    fun tracks(bill: Bill, detected: DetectedBill): Boolean =
        bill.currencyCode.equals(detected.currencyCode, ignoreCase = true) &&
            if (bill.providerKey == null) {
                BillPayee.isPaidTo(bill, detected.displayName) && BillPayee.amountFits(bill, detected.typicalAmount)
            } else {
                bill.providerKey == detected.providerKey && bill.accountRef == detected.accountRef
            }
}

/**
 * A bill the user wrote ("Rent") and the name its payments carry in Activity ("Emaar Properties"),
 * learned when the user picks the payment ([Bill.payee]). Pure.
 */
object BillPayee {

    private const val SMALLEST_SHARE = 0.5
    private const val LARGEST_SHARE = 2.0

    /** Whether [bill] is paid to [merchant]: the same name, or the same phone or utility company under another spelling. */
    fun isPaidTo(bill: Bill, merchant: String?): Boolean {
        val payee = SubscriptionRescan.keyOf(bill.payee)
        if (payee.isEmpty()) return false
        if (payee == SubscriptionRescan.keyOf(merchant)) return true
        val company = BillDetector.providerKey(bill.payee)
        return company != null && company == BillDetector.providerKey(merchant)
    }

    /** The bill can cost more or less than usual, but a small purchase at the same payee is not the bill. */
    fun amountFits(bill: Bill, amount: BigDecimal): Boolean {
        val usual = bill.amount.toDouble()
        return usual > 0.0 && amount.toDouble() / usual in SMALLEST_SHARE..LARGEST_SHARE
    }

    /** A payment of [bill]: money that left an account for its payee and is not already something else. */
    fun isPayment(bill: Bill, tx: Transaction): Boolean =
        tx.direction == TransactionDirection.DEBIT &&
            (tx.kind == TransactionKind.SPEND || tx.kind == TransactionKind.TRANSFER) &&
            !tx.historyOnly && tx.linkedTransactionId == null && tx.loanAccountId == null &&
            tx.currencyCode.equals(bill.currencyCode, ignoreCase = true) &&
            isPaidTo(bill, tx.merchant) && amountFits(bill, tx.amount)
}

/**
 * Marks a bill paid when its payment is captured. A phone or utility bill takes any amount, on any day
 * within the cycle; a bill the user wrote follows the payee they once picked ([BillPayee]).
 */
object BillAutoMatch {

    private const val DAY_MILLIS = 24L * 60 * 60 * 1000

    /** A payment counts for the cycle due on D from D-20 days to D+25 days. */
    private const val EARLY_DAYS = 20L
    private const val LATE_DAYS = 25L

    /** Two payments of one bill closer than this belong to the same cycle (the second is ignored). */
    private const val MIN_DAYS_BETWEEN_PAYMENTS = 20L

    /** The bill [tx] pays, advanced one cycle with the time recorded; null when it pays none. */
    fun match(bills: List<Bill>, tx: Transaction, zone: ZoneId = ZoneId.systemDefault()): Bill? =
        matchProvider(bills, tx, zone) ?: matchPayee(bills, tx, zone)

    /** How far from the due date a payment still counts, and how close two payments can be. Short cycles use less. */
    private class Window(bill: Bill) {
        private val cycleDays = bill.recurrence?.period?.let { it.toTotalMonths() * 30 + it.days } ?: 30L
        val early = minOf(EARLY_DAYS, cycleDays / 2)
        val late = minOf(LATE_DAYS, cycleDays * 5 / 6)
        val between = minOf(MIN_DAYS_BETWEEN_PAYMENTS, cycleDays * 2 / 3)
    }

    /** The bill keeps the amount the user gave it: rent paid with a late fee is still the same rent. */
    private fun matchPayee(bills: List<Bill>, tx: Transaction, zone: ZoneId): Bill? =
        bills
            .filter { it.providerKey == null && it.recurrence != null && BillPayee.isPayment(it, tx) }
            .mapNotNull { bill ->
                val window = Window(bill)
                val due = catchUp(bill, tx.timestampMillis, zone, window.late) ?: return@mapNotNull null
                val fromDue = tx.timestampMillis - due.nextDueDateMillis
                val sinceLast = bill.lastPaidMillis?.let { tx.timestampMillis - it }
                due.takeIf {
                    fromDue >= -window.early * DAY_MILLIS && fromDue <= window.late * DAY_MILLIS &&
                        (sinceLast == null || sinceLast >= window.between * DAY_MILLIS)
                }
            }
            .minWithOrNull(
                compareBy<Bill> { (it.amount - tx.amount).abs() }
                    .thenBy { kotlin.math.abs(it.nextDueDateMillis - tx.timestampMillis) },
            )
            ?.let { BillAdvancer.advance(it, zone) }
            ?.copy(lastPaidMillis = tx.timestampMillis)

    private fun matchProvider(bills: List<Bill>, tx: Transaction, zone: ZoneId): Bill? {
        if (tx.kind != TransactionKind.SPEND || tx.direction != TransactionDirection.DEBIT || tx.excludeFromStats) return null
        val key = BillDetector.providerKey(tx.merchant) ?: return null
        val ref = BillDetector.lineOf(tx)
        val sameProvider = bills.filter {
            it.providerKey == key && it.recurrence != null && it.currencyCode.equals(tx.currencyCode, ignoreCase = true)
        }
        // A bill for one line never takes a payment that names another line.
        val eligible = sameProvider.filter { b -> b.accountRef == null || ref == null || b.accountRef == ref }
        val exact = eligible.filter { ref != null && it.accountRef == ref }
        // A number-less payment (bank SMS only) belongs to the provider's number-less bill when there is one.
        val pool = exact.ifEmpty { if (ref == null) eligible.filter { it.accountRef == null }.ifEmpty { eligible } else eligible }
        // ...unless it is the bank's copy of a numbered line's payment the provider SMS already paid.
        if (ref == null && sameProvider.any { b ->
                b.accountRef != null && b.lastPaidMillis != null &&
                    kotlin.math.abs(tx.timestampMillis - b.lastPaidMillis) <= DAY_MILLIS &&
                    b.amount.compareTo(tx.amount.setScale(2, RoundingMode.HALF_UP)) == 0
            }
        ) return null

        return pool
            .mapNotNull { bill -> catchUp(bill, tx.timestampMillis, zone)?.let { bill to it } }
            .filter { (_, due) -> paysCycle(due, tx.timestampMillis) }
            .filter { (bill, _) -> bill.lastPaidMillis == null || tx.timestampMillis - bill.lastPaidMillis >= MIN_DAYS_BETWEEN_PAYMENTS * DAY_MILLIS }
            .minByOrNull { (_, due) -> kotlin.math.abs(due.nextDueDateMillis - tx.timestampMillis) }
            ?.let { (_, due) ->
                val advanced = BillAdvancer.advance(due, zone) ?: return null
                advanced.copy(amount = tx.amount.setScale(2, RoundingMode.HALF_UP), lastPaidMillis = tx.timestampMillis)
            }
    }

    /**
     * A payment's line became known after it was matched (the bank SMS arrived first and paid the
     * number-less bill; the provider receipt then named the line). Returns the bills to save: the
     * wrongly paid number-less bill put back one cycle, and the numbered line's bill paid instead.
     */
    fun reassign(bills: List<Bill>, tx: Transaction, zone: ZoneId = ZoneId.systemDefault()): List<Bill> {
        val key = BillDetector.providerKey(tx.merchant) ?: return emptyList()
        val ref = BillDetector.lineOf(tx) ?: return emptyList()
        val changed = mutableListOf<Bill>()
        val wrong = bills.firstOrNull {
            it.providerKey == key && it.accountRef == null && it.lastPaidMillis == tx.timestampMillis
        }
        if (wrong != null) changed += wrong.copy(nextDueDateMillis = retreat(wrong, zone), lastPaidMillis = null)
        val numbered = bills.filter { it.providerKey == key && it.accountRef == ref }
        if (numbered.none { it.lastPaidMillis == tx.timestampMillis }) {
            match(numbered, tx, zone)?.let { changed += it }
        }
        return changed
    }

    /** One cycle back (the inverse of [BillAdvancer.advance] for a monthly-or-longer bill). */
    private fun retreat(bill: Bill, zone: ZoneId): Long {
        val period = bill.recurrence?.period ?: return bill.nextDueDateMillis
        var prev = Instant.ofEpochMilli(bill.nextDueDateMillis).atZone(zone).minus(period)
        val anchor = bill.dueDayAnchor
        if (period.toTotalMonths() > 0 && anchor != null) {
            prev = prev.withDayOfMonth(minOf(anchor, prev.toLocalDate().lengthOfMonth()))
        }
        return prev.toInstant().toEpochMilli()
    }

    private fun paysCycle(bill: Bill, paidAt: Long): Boolean =
        paidAt >= bill.nextDueDateMillis - EARLY_DAYS * DAY_MILLIS && paidAt <= bill.nextDueDateMillis + LATE_DAYS * DAY_MILLIS

    /** Moves a bill whose due date is long past (missed months) forward to the cycle the payment belongs to. */
    private fun catchUp(bill: Bill, paidAt: Long, zone: ZoneId, lateDays: Long = LATE_DAYS): Bill? {
        var current = bill
        var steps = 0
        while (paidAt > current.nextDueDateMillis + lateDays * DAY_MILLIS && steps < 36) {
            current = BillAdvancer.advance(current, zone) ?: return null
            steps++
        }
        return current
    }
}

/** A bill's past payments (a provider's, or the learned payee's), and the captured ones that could still be attached to it. */
object BillHistory {

    private const val LOOKBACK_DAYS = 365L

    private fun isProviderSpend(bill: Bill, tx: Transaction): Boolean =
        bill.providerKey != null &&
            tx.kind == TransactionKind.SPEND && !tx.excludeFromStats && tx.direction == TransactionDirection.DEBIT &&
            BillDetector.providerKey(tx.merchant) == bill.providerKey &&
            tx.currencyCode.equals(bill.currencyCode, ignoreCase = true)

    /** Payments that count for [bill]: its own line when it has a number, else the number-less ones. Newest first. */
    fun paymentsFor(bill: Bill, transactions: List<Transaction>): List<Transaction> =
        transactions
            .filter {
                if (bill.providerKey == null) BillPayee.isPayment(bill, it)
                else isProviderSpend(bill, it) && BillDetector.lineOf(it) == bill.accountRef
            }
            .sortedByDescending { it.timestampMillis }

    /**
     * Number-less payments of the same provider in the last year that a numbered bill could take
     * (their SMS names no line). Empty for a bill without a line, which already counts them all.
     */
    fun candidates(bill: Bill, transactions: List<Transaction>, nowMillis: Long): List<Transaction> {
        if (bill.accountRef == null) return emptyList()
        val since = nowMillis - LOOKBACK_DAYS * 24L * 60 * 60 * 1000
        return transactions
            .filter { isProviderSpend(bill, it) && BillDetector.lineOf(it) == null && it.timestampMillis >= since }
            .sortedByDescending { it.timestampMillis }
    }
}

/**
 * Payments recorded twice before 0.137.0 merged them at capture: the bank's deduction SMS and the
 * provider's receipt (which names the line), same provider, same amount, within a day.
 */
object BillDuplicateFinder {

    private const val WINDOW_MILLIS = 24L * 60 * 60 * 1000

    /** [keep] stays (the bank row, which carries the account), [remove] is the receipt copy, [ref] its line. */
    data class Duplicate(val keep: Transaction, val remove: Transaction, val ref: String)

    fun pairs(transactions: List<Transaction>): List<Duplicate> {
        val bills = transactions.filter {
            it.kind == TransactionKind.SPEND && !it.excludeFromStats && it.direction == TransactionDirection.DEBIT &&
                BillDetector.providerKey(it.merchant) != null
        }
        // A receipt names the line in its OWN text. A bank row that got a line stored later (merged at
        // capture, or added from the payment history) is not a receipt: pairing it would delete a
        // genuine second payment of another line made the same day for the same amount.
        val numbered = bills.filter { BillDetector.accountRef(it.rawMessage) != null }
        val plain = bills.filter { BillDetector.lineOf(it) == null }.toMutableList()
        val result = mutableListOf<Duplicate>()
        for (receipt in numbered.sortedBy { it.timestampMillis }) {
            val key = BillDetector.providerKey(receipt.merchant)
            val bank = plain
                .filter {
                    BillDetector.providerKey(it.merchant) == key &&
                        it.currencyCode.equals(receipt.currencyCode, ignoreCase = true) &&
                        it.amount.compareTo(receipt.amount) == 0 &&
                        kotlin.math.abs(it.timestampMillis - receipt.timestampMillis) <= WINDOW_MILLIS &&
                        !sameSender(it, receipt)
                }
                .minByOrNull { kotlin.math.abs(it.timestampMillis - receipt.timestampMillis) } ?: continue
            plain.remove(bank)
            // Keep whichever row is filed into an account (normally the bank's), else the bank row.
            val keepBank = bank.accountId != null || receipt.accountId == null
            val keep = if (keepBank) bank else receipt
            val remove = if (keepBank) receipt else bank
            result += Duplicate(keep, remove, BillDetector.lineOf(receipt)!!)
        }
        return result
    }

    /** Both senders known and equal: two messages from one sender are two payments, not bank + receipt. */
    private fun sameSender(a: Transaction, b: Transaction): Boolean {
        val x = a.sender?.trim().orEmpty()
        val y = b.sender?.trim().orEmpty()
        return x.isNotEmpty() && x.equals(y, ignoreCase = true)
    }
}
