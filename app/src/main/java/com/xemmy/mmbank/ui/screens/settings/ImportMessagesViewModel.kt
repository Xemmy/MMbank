package com.xemmy.mmbank.ui.screens.settings

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.model.IgnoredKeyword
import com.xemmy.mmbank.domain.model.IgnoredMessagePattern
import com.xemmy.mmbank.domain.parser.PastedMessageSplitter
import com.xemmy.mmbank.domain.usecase.ImportPastedMessagesUseCase
import com.xemmy.mmbank.domain.usecase.MessageImports
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Backs both halves of the "Import & ignore messages" screen: pasting a
 * backlog in to be recorded, and pasting an example in to stop capturing
 * messages like it.
 *
 * The single [busy] guard follows [SettingsViewModel]'s convention — one
 * boolean per ViewModel that every mutating action checks on entry, so a
 * double-tap can't run an import twice.
 */
class ImportMessagesViewModel(private val container: AppContainer) : ViewModel() {

    var importInput by mutableStateOf("")
    var ignoreInput by mutableStateOf("")
    var keywordInput by mutableStateOf("")

    var busy by mutableStateOf(false)
        private set

    /** The import that is running, or how the last one went. It carries on if this page is left. */
    val importing: StateFlow<MessageImports.State> = container.messageImports.state

    var statusMessage by mutableStateOf<String?>(null)
        private set

    fun clearStatus() {
        statusMessage = null
    }

    val ignored: StateFlow<List<IgnoredMessagePattern>> = container.ignoredMessageRepository
        .observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val keywords: StateFlow<List<IgnoredKeyword>> = container.ignoredKeywordRepository
        .observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun addKeyword() {
        if (busy || keywordInput.isBlank()) return
        viewModelScope.launch {
            busy = true
            runCatching {
                container.ignoredKeywordRepository.add(keywordInput, System.currentTimeMillis())
            }.onSuccess { stored ->
                statusMessage = if (stored) {
                    keywordInput = ""
                    container.say("vm_messages_containing_that_will_be_skipped", "Messages containing that will be skipped from now on")
                } else {
                    container.say("vm_keywords_need_at_least_3_characters", "Keywords need at least 3 characters")
                }
            }.onFailure {
                container.recordError("ImportMessagesViewModel.addKeyword", it)
                statusMessage = container.say("vm_couldn_t_save", "Couldn't save: %1\$s", it.message)
            }
            busy = false
        }
    }

    fun deleteKeyword(id: Long) {
        if (busy) return
        viewModelScope.launch {
            busy = true
            runCatching { container.ignoredKeywordRepository.delete(id) }
                .onFailure {
                    container.recordError("ImportMessagesViewModel.deleteKeyword", it)
                    statusMessage = container.say("vm_couldn_t_remove", "Couldn't remove: %1\$s", it.message)
                }
            busy = false
        }
    }

    /** How many messages the current paste would import, so the button can say so. */
    val pendingCount: Int by derivedStateOf { PastedMessageSplitter.split(importInput).size }

    fun import() {
        val pasted = importInput
        if (busy || pasted.isBlank()) return
        val started = container.messageImports.start("ImportMessagesViewModel.import") { onProgress ->
            container.importPastedMessages(pasted, System.currentTimeMillis(), onProgress)
        }
        if (!started) return
        statusMessage = null
        whenDone { summary ->
            // Only clear the box on a clean run: if some messages didn't
            // parse, the text is the only copy the user still has of them.
            if (summary.unparsed == 0 && importInput == pasted) importInput = ""
        }
    }

    /** Reads the inbox on IO (READ_SMS must be granted), imports what looks financial, then rescans subscriptions. */
    fun importInbox(context: android.content.Context) {
        if (busy) return
        val app = context.applicationContext
        val started = container.messageImports.start("ImportMessagesViewModel.importInbox") { onProgress ->
            val now = System.currentTimeMillis()
            val picked = withContext(Dispatchers.IO) {
                com.xemmy.mmbank.domain.parser.InboxSmsSelector.select(readInbox(app, now), now)
            }
            val summary = container.importPastedMessages.importInbox(picked, onProgress)
            if (summary.imported > 0) {
                container.subscriptionRepository.rescan(container.transactionRepository.getAllReal())
            }
            summary
        }
        if (!started) return
        statusMessage = null
        whenDone { summary ->
            if (summary.total == 0) statusMessage = container.say("vm_no_bank_messages_found_in_the_last_90_da", "No bank messages found in the last 90 days")
        }
    }

    private fun whenDone(then: (ImportPastedMessagesUseCase.Summary) -> Unit) {
        viewModelScope.launch {
            val end = importing.first { it !is MessageImports.State.Running }
            if (end is MessageImports.State.Done) then(end.summary)
        }
    }

    private fun readInbox(context: android.content.Context, now: Long): List<com.xemmy.mmbank.domain.parser.InboxSms> {
        val since = now - com.xemmy.mmbank.domain.parser.InboxSmsSelector.DEFAULT_DAYS * 24L * 60 * 60 * 1000
        val out = mutableListOf<com.xemmy.mmbank.domain.parser.InboxSms>()
        context.contentResolver.query(
            android.provider.Telephony.Sms.Inbox.CONTENT_URI,
            arrayOf(
                android.provider.Telephony.Sms.ADDRESS,
                android.provider.Telephony.Sms.BODY,
                android.provider.Telephony.Sms.DATE,
            ),
            "${android.provider.Telephony.Sms.DATE} >= ?", arrayOf(since.toString()),
            "${android.provider.Telephony.Sms.DATE} DESC",
        )?.use { c ->
            while (c.moveToNext()) {
                out += com.xemmy.mmbank.domain.parser.InboxSms(c.getString(0).orEmpty(), c.getString(1).orEmpty(), c.getLong(2))
            }
        }
        return out
    }

    fun addIgnorePattern() {
        if (busy || ignoreInput.isBlank()) return
        viewModelScope.launch {
            busy = true
            runCatching {
                container.ignoredMessageRepository.add(ignoreInput, System.currentTimeMillis())
            }.onSuccess { stored ->
                statusMessage = if (stored) {
                    ignoreInput = ""
                    container.say("vm_messages_like_this_one_will_be_skipped_f", "Messages like this one will be skipped from now on")
                } else {
                    container.say("vm_that_sample_has_no_words_to_match_on_pas", "That sample has no words to match on — paste the message text itself")
                }
            }.onFailure {
                container.recordError("ImportMessagesViewModel.addIgnorePattern", it)
                statusMessage = container.say("vm_couldn_t_save", "Couldn't save: %1\$s", it.message)
            }
            busy = false
        }
    }

    fun deleteIgnorePattern(id: Long) {
        if (busy) return
        viewModelScope.launch {
            busy = true
            runCatching { container.ignoredMessageRepository.delete(id) }
                .onSuccess { statusMessage = container.say("vm_removed_messages_like_it_will_be_capture", "Removed — messages like it will be captured again") }
                .onFailure {
                    container.recordError("ImportMessagesViewModel.deleteIgnorePattern", it)
                    statusMessage = container.say("vm_couldn_t_remove", "Couldn't remove: %1\$s", it.message)
                }
            busy = false
        }
    }
}
