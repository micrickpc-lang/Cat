package dev.cat.browser

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.mozilla.geckoview.GeckoRuntime

@Stable
internal class BrowserTabs(private val runtime: GeckoRuntime) {
    private var closed = false
    private var nextId = 1
    var tabs by mutableStateOf(listOf(createTab()))
        private set
    var selected by mutableStateOf(tabs.single())
        private set

    fun openTab() {
        if (closed) return
        val tab = createTab()
        tabs = tabs + tab
        select(tab)
    }

    fun select(tab: BrowserSession) {
        if (closed || tab !in tabs || tab === selected) return
        selected.setVisible(false)
        selected = tab
    }

    fun closeTab(tab: BrowserSession) {
        if (closed) return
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

    fun close() {
        if (closed) return
        closed = true
        tabs.forEach(BrowserSession::close)
    }

    private fun createTab(): BrowserSession = BrowserSession(runtime, nextId++)
}
