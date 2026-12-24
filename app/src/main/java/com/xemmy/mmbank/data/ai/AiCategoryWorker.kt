package com.xemmy.mmbank.data.ai

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.xemmy.mmbank.MMBankApp
import com.xemmy.mmbank.domain.ai.LocalAiEngine
import com.xemmy.mmbank.domain.categorize.AiCategoryFallback
import com.xemmy.mmbank.domain.paylater.PayLaterAttribution
import java.time.ZoneId
import kotlinx.coroutines.flow.first

/**
 * The AI step for categories: runs after the offline shop list failed for some waiting payments.
 * Asks the user's AI provider (the same one as Gate 2, so the same opt-in, daily budget, call log
 * and redaction) about up to 20 shops at once, sending only the cleaned shop names. Each answer
 * that names a known shop type becomes a pending suggestion the user accepts in Review; nothing is
 * filed by itself and a learned rule is never touched.
 *
 * Best effort like [AiParsingWorker]: every failure ends quietly with `success`, no retries, so a
 * broken provider can never turn into a retry storm.
 */
class AiCategoryWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as MMBankApp).container
        val prefs = container.preferences
        if (!prefs.aiParsingEnabled) return Result.success()
        val manager = container.localAiManager
        if (!manager.isConfigured()) return Result.success()

        val now = System.currentTimeMillis()
        val categories = container.categoryRepository.observeAll().first()
        val plans = container.payLaterRepository.observePlansReal().first()
        val installments = container.payLaterRepository.observeInstallmentsReal().first()
        val splitIds = plans.flatMap { plan ->
            listOfNotNull(plan.sourceTransactionId) + PayLaterAttribution.paymentIds(plan, installments)
        }.toSet()
        val asked = AiCategoryFallback.decode(prefs.aiCategoryAsked)
        val asks = AiCategoryFallback.pickAsks(
            // The user's own payments whatever Demo mode shows; nothing is asked about a sample one.
            transactions = container.transactionRepository.getAllReal(),
            categories = categories,
            splitIds = splitIds,
            closedMonths = prefs.closedMonths,
            zone = ZoneId.systemDefault(),
            asked = asked,
            now = now,
        )
        if (asks.isEmpty()) return Result.success()

        val engine = manager.engine()
        if (!engine.isReady) return Result.success()
        // One request per batch, from the same daily allowance as Gate 2.
        if (!container.consumeAiBudget()) return Result.success()

        val generated = engine.generate(AiCategoryFallback.buildPrompt(asks), LocalAiEngine.DEFAULT_MAX_TOKENS)
            .getOrNull() ?: return Result.success()
        val suggestions = AiCategoryFallback.suggestions(
            asks, AiCategoryFallback.parseAnswer(generated, asks.size), categories,
        )
        for (s in suggestions) {
            for (merchant in s.merchants) {
                // suggestPending refuses a merchant that already has a confirmed rule.
                runCatching {
                    container.categoryRepository.suggestPending(merchant, s.category.name, s.category.icon, s.category.colorHex)
                }
            }
        }
        // Answered or "unknown": either way this shop is not asked about again for 30 days.
        prefs.aiCategoryAsked = AiCategoryFallback.encode(
            AiCategoryFallback.remember(asked, asks.map { it.key }, now),
        )
        // More shops waiting than one batch held: carry on (the asked-list shrinks the next batch).
        if (asks.size == AiCategoryFallback.BATCH_SIZE) container.scheduleAiCategoryFallback(continuation = true)
        return Result.success()
    }

    companion object {
        const val WORK_NAME = "ai_category_fallback"
        const val MORE_WORK_NAME = "ai_category_fallback_more"
    }
}
