package dev.cat.browser

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.StorageController.ClearFlags

@Stable
internal class BrowserTabs(private val runtime: GeckoRuntime) {
    private var closed = false
    val clearing: Boolean get() = clearInProgress
    private var nextId = 1
    var tabs by mutableStateOf(listOf(createTab()))
        private set
    var selected by mutableStateOf(tabs.single())
        private set

    fun openTab() {
        if (closed || clearing) return
        val tab = createTab()
        tabs = tabs + tab
        select(tab)
    }

    fun select(tab: BrowserSession) {
        if (closed || clearing || tab !in tabs || tab === selected) return
        selected = tab
    }

    fun closeTab(tab: BrowserSession) {
        if (closed || clearing) return
        val index = tabs.indexOf(tab)
        if (index == -1) return

        tab.close()
        val remaining = tabs - tab
        if (remaining.isEmpty()) {
            // End the old private epoch before opening another Gecko session.
            val fresh = createTab()
            tabs = listOf(fresh)
            selected = fresh
        } else {
            tabs = remaining
            if (tab === selected) selected = remaining[index.coerceAtMost(remaining.lastIndex)]
        }
    }

    fun closeOtherTabs(keep: BrowserSession) {
        if (closed || clearing || keep !in tabs) return
        tabs.filterNot { it === keep }.forEach(BrowserSession::close)
        tabs = listOf(keep)
        selected = keep
    }

    fun closeAllTabs() {
        if (closed || clearing) return
        tabs.forEach(BrowserSession::close)
        resetToBlank()
    }

    fun clearBrowsingData(onComplete: (Boolean) -> Unit) {
        if (closed || clearing) return
        clearInProgress = true
        tabs.forEach(BrowserSession::close)
        val flags = ClearFlags.COOKIES or ClearFlags.DOM_STORAGES or ClearFlags.ALL_CACHES or
            ClearFlags.AUTH_SESSIONS or ClearFlags.PERMISSIONS
        fun complete(success: Boolean) {
            clearInProgress = false
            if (closed) return
            resetToBlank()
            onComplete(success)
        }
        runtime.storageController.clearData(flags).accept({ complete(true) }, { complete(false) })
    }

    fun close() {
        if (closed) return
        closed = true
        tabs.forEach(BrowserSession::close)
    }

    private fun createTab(): BrowserSession = BrowserSession(runtime, nextId++)

    private fun resetToBlank() {
        val tab = createTab()
        tabs = listOf(tab)
        selected = tab
    }

    private companion object {
        // Gecko clears the whole app profile, including when Android replaces the activity mid-operation.
        var clearInProgress by mutableStateOf(false)
    }
}
