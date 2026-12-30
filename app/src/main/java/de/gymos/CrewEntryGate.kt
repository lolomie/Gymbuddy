package de.gymos

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** An exported Activity action is only a request to show an in-app confirmation. */
internal class CrewEntryGate(private val configured: Boolean) {
    private val _selected = MutableStateFlow(false)
    private val _pending = MutableStateFlow(false)
    val selected = _selected.asStateFlow()
    val pending = _pending.asStateFlow()

    fun requestFromIntent(action: String): Boolean {
        if (action != "gymos.crew") return false
        if (configured && !_selected.value) _pending.value = true
        return true
    }

    /** Normal bottom navigation is an explicit user gesture and remains one tap. */
    fun openFromTab() {
        _pending.value = false
        if (configured) _selected.value = true
    }

    fun confirm(accept: Boolean) {
        val requested = _pending.value
        _pending.value = false
        if (requested && accept && configured) _selected.value = true
    }

    fun leave() {
        _pending.value = false
        _selected.value = false
    }
}
