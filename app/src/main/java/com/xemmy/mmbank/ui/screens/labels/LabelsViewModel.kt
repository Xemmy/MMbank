package com.xemmy.mmbank.ui.screens.labels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xemmy.mmbank.di.AppContainer
import com.xemmy.mmbank.domain.label.LabelRules
import com.xemmy.mmbank.domain.model.Label
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class LabelRow(val label: Label, val uses: Int)

class LabelsViewModel(private val container: AppContainer) : ViewModel() {

    /** Null until the labels were read once, so "no labels yet" never flashes on opening. */
    val rows: StateFlow<List<LabelRow>?> = combine(
        container.labelRepository.observeAll(),
        container.labelRepository.observeLinks(),
    ) { labels, links ->
        val counts = LabelRules.useCounts(links)
        labels.map { LabelRow(it, counts[it.id] ?: 0) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    fun consumeMessage() { _message.value = null }

    fun create(name: String) = container.userAction("LabelsViewModel.create") {
        if (container.labelRepository.create(name) == null) _message.value = container.say("vm_enter_a_name", "Enter a name")
    }

    fun rename(id: Long, name: String) = container.userAction("LabelsViewModel.rename") {
        if (!container.labelRepository.rename(id, name)) _message.value = container.say("vm_that_name_is_empty_or_already_used", "That name is empty or already used")
    }

    fun delete(id: Long) = container.userAction("LabelsViewModel.delete") { container.labelRepository.delete(id) }

    fun merge(from: Long, into: Long) = container.userAction("LabelsViewModel.merge") { container.labelRepository.merge(from, into) }
}
