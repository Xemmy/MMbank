package com.xemmy.mmbank.domain.usecase

import com.xemmy.mmbank.domain.model.Transaction
import com.xemmy.mmbank.domain.paylater.PayLaterAttribution

/** A field a payment's detail sheet can change in place (0.181.0). */
enum class QuickField { CATEGORY, ACCOUNT, PERSON }

/** The value of one [QuickField]: an id for a category or account, a name for a person. */
sealed interface QuickValue {
    data class Id(val id: Long?) : QuickValue
    data class Name(val name: String?) : QuickValue

    companion object {
        /** A blank name is "nobody", the same as none. */
        fun person(name: String?): QuickValue = Name(name?.trim()?.takeIf { it.isNotEmpty() })

        fun of(transaction: Transaction, field: QuickField): QuickValue = when (field) {
            QuickField.CATEGORY -> Id(transaction.categoryId)
            QuickField.ACCOUNT -> Id(transaction.accountId)
            QuickField.PERSON -> person(transaction.person)
        }
    }
}

/**
 * One change made on the detail sheet. [original] is the row as it was before the first change to
 * this field: what Undo puts back, and what learning reads once the sheet closes.
 */
data class QuickEdit(
    val original: Transaction,
    val field: QuickField,
    val after: QuickValue,
    /** The row is part of a Pay Later split, which never teaches a category rule. */
    val inSplit: Boolean = false,
) {
    val transactionId: Long get() = original.id
    // `this.field`: a bare `field` inside a getter is the backing field.
    val before: QuickValue get() = QuickValue.of(original, this.field)
    val changed: Boolean get() = before != after
}

/** What a closed sheet teaches: the merchant's category or account. A person never teaches a rule. */
sealed interface QuickLesson {
    data class Category(val original: Transaction, val merchant: String, val categoryId: Long) : QuickLesson
    data class Account(val merchant: String, val accountId: Long) : QuickLesson
}

/**
 * The changes made on an open detail sheet, each with an Undo (0.181.0).
 *
 * The row is written at once; what the change teaches (the merchant's category or account rule,
 * which also back-fills that merchant's other rows) waits until the sheet closes ([lessons]), so an
 * Undo never leaves a rule or a back-filled row behind.
 */
data class QuickEdits(val edits: List<QuickEdit> = emptyList()) {

    val isEmpty: Boolean get() = edits.isEmpty()

    fun find(transactionId: Long, field: QuickField): QuickEdit? =
        edits.firstOrNull { it.transactionId == transactionId && it.field == field }

    /**
     * Adds [edit]. A second change to the same field keeps the first one's [QuickEdit.original],
     * so Undo still goes back to how the row was; a change back to that value drops out.
     */
    fun record(edit: QuickEdit): QuickEdits {
        val earlier = find(edit.transactionId, edit.field)
        val merged = earlier?.copy(after = edit.after, inSplit = earlier.inSplit || edit.inSplit) ?: edit
        val rest = without(edit.transactionId, edit.field).edits
        return QuickEdits(if (merged.changed) rest + merged else rest)
    }

    fun without(transactionId: Long, field: QuickField): QuickEdits =
        QuickEdits(edits.filterNot { it.transactionId == transactionId && it.field == field })

    /** The fields of [transactionId] that can be undone right now. */
    fun undoable(transactionId: Long): Set<QuickField> =
        edits.filter { it.transactionId == transactionId }.map { it.field }.toSet()

    /**
     * What to learn now the sheet has closed. Clearing a value teaches nothing ("not this" is not a
     * rule), nor does a row with no merchant, and a category picked on a row of a split or on a
     * payment to a Pay Later provider never becomes a rule ([PayLaterAttribution.learnsMerchantRule]).
     */
    fun lessons(): List<QuickLesson> = edits.mapNotNull { edit ->
        val merchant = edit.original.merchant?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        val id = (edit.after as? QuickValue.Id)?.id ?: return@mapNotNull null
        when (edit.field) {
            QuickField.CATEGORY ->
                if (PayLaterAttribution.learnsMerchantRule(edit.original, edit.inSplit)) {
                    QuickLesson.Category(edit.original, merchant, id)
                } else {
                    null
                }
            QuickField.ACCOUNT -> QuickLesson.Account(merchant, id)
            QuickField.PERSON -> null
        }
    }
}
