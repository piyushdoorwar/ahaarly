package com.piyushdoorwar.ahaarly.ui.components

/**
 * NV-14: the tabs I visited, with Chat as the base. Opening a tab puts it at the end (moving it
 * if it is already there); opening Chat clears the trail. Back goes to the one before the end.
 */
internal class TabTrail {
    private val trail = mutableListOf(AppTab.CHAT)

    val tabs: List<AppTab> get() = trail.toList()
    /** The tab back would return to, or null when only Chat is left (back then leaves the app). */
    val previous: AppTab? get() = trail.getOrNull(trail.lastIndex - 1)

    fun visit(tab: AppTab) {
        if (tab == AppTab.CHAT) { trail.clear(); trail.add(AppTab.CHAT); return }
        if (trail.lastOrNull() == tab) return
        trail.remove(tab)
        trail.add(tab)
    }

    /** Drops the current tab and returns the one back goes to, or null at the base. */
    fun back(): AppTab? {
        if (trail.size < 2) return null
        trail.removeAt(trail.lastIndex)
        return trail.last()
    }
}
