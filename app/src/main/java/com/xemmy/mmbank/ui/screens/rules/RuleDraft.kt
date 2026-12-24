package com.xemmy.mmbank.ui.screens.rules

import com.xemmy.mmbank.domain.model.CapturedMessage
import com.xemmy.mmbank.domain.model.ParsedTransaction
import com.xemmy.mmbank.domain.model.ParsingRule
import com.xemmy.mmbank.domain.model.TransactionDirection
import com.xemmy.mmbank.domain.model.TransactionKind
import com.xemmy.mmbank.domain.model.TransactionSource
import com.xemmy.mmbank.domain.parser.RuleCompiler
import com.xemmy.mmbank.domain.parser.TransactionParser
import com.xemmy.mmbank.util.AmountInput

/**
 * What the rule editor holds while the user types. Pure, so what is saved, what counts as an
 * unsaved change and what the tester says are unit tested.
 */
data class RuleDraft(
    val name: String = "",
    val pattern: String = "",
    val senderPattern: String = "",
    val direction: TransactionDirection = TransactionDirection.DEBIT,
    val defaultCurrency: String = "",
    val priorityText: String = DEFAULT_PRIORITY.toString(),
    val sampleText: String = "",
    /** Account matched transactions are pinned to; null = detect from the message. */
    val assignAccountId: Long? = null,
    /** Kind matched transactions get; null = classify automatically. */
    val assignKind: TransactionKind? = null,
) : java.io.Serializable {
    val patternValid: Boolean get() = RuleCompiler.validate(pattern) == null
    val senderValid: Boolean get() = RuleCompiler.validateSender(senderPattern) == null
    val canSave: Boolean get() = name.isNotBlank() && patternValid && senderValid

    /** The other way of money; a kind that only exists for the old one goes back to automatic. */
    fun withDirection(new: TransactionDirection): RuleDraft = copy(
        direction = new,
        assignKind = assignKind?.takeIf { it.fixedDirection == null || it.fixedDirection == new },
    )

    /** The rule to save over [original], or null while something required is missing or wrong. */
    fun toRule(original: ParsingRule?, id: Long): ParsingRule? {
        if (!canSave) return null
        return RuleEditorMerge.apply(
            original = original,
            id = id,
            name = name.trim(),
            pattern = pattern,
            senderPattern = senderPattern.trim().takeIf { it.isNotEmpty() },
            direction = direction,
            defaultCurrency = defaultCurrency.trim().uppercase().takeIf { it.isNotEmpty() },
            priority = AmountInput.wholeNumber(priorityText) ?: DEFAULT_PRIORITY,
            sampleText = sampleText.takeIf { it.isNotBlank() },
            assignAccountId = assignAccountId,
            assignKind = assignKind,
        )
    }

    /**
     * What the pattern reads from the pasted message, on the same path as live capture. The name
     * plays no part, so an unnamed rule can be tested; a pasted message has no sender, so the
     * sender filter is left out instead of rejecting every test.
     */
    fun preview(fallbackCurrency: String, nowMillis: Long): ParsedTransaction? {
        if (sampleText.isBlank()) return null
        val rule = copy(name = "preview", senderPattern = "").toRule(original = null, id = 0) ?: return null
        val compiled = RuleCompiler.compile(rule) ?: return null
        return TransactionParser(listOf(compiled), fallbackCurrency).parse(
            CapturedMessage(
                source = TransactionSource.MANUAL,
                sender = null,
                title = null,
                body = sampleText,
                timestampMillis = nowMillis,
            ),
        )
    }

    companion object {
        const val DEFAULT_PRIORITY = 100

        fun of(rule: ParsingRule) = RuleDraft(
            name = rule.name,
            pattern = rule.pattern,
            senderPattern = rule.senderPattern.orEmpty(),
            direction = rule.direction,
            defaultCurrency = rule.defaultCurrency.orEmpty(),
            priorityText = rule.priority.toString(),
            sampleText = rule.sampleText.orEmpty(),
            assignAccountId = rule.assignAccountId,
            assignKind = rule.assignKind,
        )
    }
}
