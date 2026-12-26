/*
 * T7 Navigation State
 *
 * Owns navigation state for the T7 presentation layer. It does not own Telegram
 * fragments, account state, or message data; destinations are resolved by the
 * integration layer so existing Telegram flows remain authoritative.
 *
 * Licensed under GPL-3.0-or-later; see repository ADDITIONAL_TERMS.md.
 */
package com.exteragram.messenger.t7.navigation

/**
 * Stable destinations understood by the T7 shell.
 *
 * Keep these identifiers independent from fragment classes. The integration layer
 * maps a destination to the existing Telegram/ExteraGram screen or a native T7 screen.
 */
enum class T7Destination {
    CHATS,
    CALLS,
    CONTACTS,
    PROFILE,
    MARKET,
    COLLECTIONS,
    SETTINGS,
    PLUGINS
}

/**
 * A configurable tab in the T7 shell.
 *
 * The shell can rearrange or hide tabs without changing the underlying destination.
 */
data class T7NavigationTab(
    val destination: T7Destination,
    val label: String,
    val visible: Boolean = true
)

/**
 * Immutable navigation snapshot. A UI controller can render this state and submit
 * user actions through [T7NavigationController].
 */
data class T7NavigationSnapshot(
    val selectedTab: T7Destination,
    val backStack: List<T7Destination>,
    val tabs: List<T7NavigationTab>
) {
    val canGoBack: Boolean
        get() = backStack.isNotEmpty()

    val visibleTabs: List<T7NavigationTab>
        get() = tabs.filter { it.visible }
}

/**
 * Small presentation-layer navigation controller.
 *
 * This deliberately does not instantiate fragments or intercept Telegram back
 * handling. It only records T7 navigation intent; the host Activity integration
 * must perform the actual screen transition and preserve Telegram lifecycle rules.
 */
class T7NavigationController(
    initialTabs: List<T7NavigationTab> = defaultTabs(),
    initialDestination: T7Destination = T7Destination.CHATS
) {
    private var tabs: List<T7NavigationTab> = normalizeTabs(initialTabs, initialDestination)
    private var selectedTab: T7Destination = initialDestination
    private val backStack = ArrayList<T7Destination>()

    @Synchronized
    fun snapshot(): T7NavigationSnapshot = T7NavigationSnapshot(
        selectedTab = selectedTab,
        backStack = backStack.toList(),
        tabs = tabs.toList()
    )

    /** Select a top-level destination and clear transient screen history. */
    @Synchronized
    fun selectTab(destination: T7Destination): T7NavigationSnapshot {
        require(tabs.any { it.visible && it.destination == destination }) {
            "Destination is not an enabled T7 tab: $destination"
        }
        if (selectedTab != destination) {
            selectedTab = destination
            backStack.clear()
        }
        return snapshot()
    }

    /** Push a detail destination without changing the configured top-level tabs. */
    @Synchronized
    fun push(destination: T7Destination): T7NavigationSnapshot {
        if (destination != selectedTab) {
            backStack.add(selectedTab)
            selectedTab = destination
        }
        return snapshot()
    }

    /** Return to the previous destination. Returns null when there is no T7 entry. */
    @Synchronized
    fun pop(): T7NavigationSnapshot? {
        if (backStack.isEmpty()) return null
        selectedTab = backStack.removeAt(backStack.lastIndex)
        return snapshot()
    }

    /** Replace tab layout while keeping the current destination valid. */
    @Synchronized
    fun updateTabs(newTabs: List<T7NavigationTab>): T7NavigationSnapshot {
        tabs = normalizeTabs(newTabs, selectedTab)
        if (tabs.none { it.visible && it.destination == selectedTab }) {
            selectedTab = tabs.first { it.visible }.destination
            backStack.clear()
        }
        return snapshot()
    }

    companion object {
        @JvmStatic
        fun defaultTabs(): List<T7NavigationTab> = listOf(
            T7NavigationTab(T7Destination.CHATS, "Chats"),
            T7NavigationTab(T7Destination.CALLS, "Calls"),
            T7NavigationTab(T7Destination.CONTACTS, "Contacts"),
            T7NavigationTab(T7Destination.PROFILE, "Profile")
        )

        private fun normalizeTabs(
            source: List<T7NavigationTab>,
            fallback: T7Destination
        ): List<T7NavigationTab> {
            val unique = source.distinctBy { it.destination }
            require(unique.any { it.visible }) { "At least one T7 navigation tab must be visible" }
            return if (unique.any { it.visible && it.destination == fallback }) {
                unique
            } else {
                unique
            }
        }
    }
}
