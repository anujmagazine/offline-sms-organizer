package org.newsms.organizer.ui

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.newsms.organizer.Graph

/** A long-running job (import, export, re-scan) shown with progress. Survives leaving the screen. */
data class OpState(
    val title: String,
    val running: Boolean,
    val done: Int = 0,
    val total: Int = 0,
    val result: String? = null,
    val failed: Boolean = false,
)

object Ops {
    private val _state = MutableStateFlow<OpState?>(null)
    val state: StateFlow<OpState?> = _state

    val busy: Boolean get() = _state.value?.running == true

    fun run(title: String, block: suspend (progress: (Int, Int) -> Unit) -> String) {
        if (busy) return
        _state.value = OpState(title, running = true)
        Graph.scope.launch {
            try {
                val result = block { done, total -> _state.value = OpState(title, true, done, total) }
                _state.value = OpState(title, running = false, result = result)
            } catch (e: Throwable) { // also out of memory on a huge file: never leave the job "running"
                // Message text is never included here, only the kind of error.
                _state.value = OpState(title, running = false, result = "Failed: ${e.message ?: e.javaClass.simpleName}", failed = true)
            }
        }
    }

    fun dismiss() {
        if (!busy) _state.value = null
    }
}
