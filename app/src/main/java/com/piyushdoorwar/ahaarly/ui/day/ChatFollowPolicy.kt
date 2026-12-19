package com.piyushdoorwar.ahaarly.ui.day

/** CS-01: only user scroll intent changes follow; layout growth is not user navigation. */
internal fun chatFollowAfterScroll(following: Boolean, towardHistory: Boolean, atEnd: Boolean): Boolean =
    if (towardHistory) false else atEnd || following

/** The overlay never reserves space and is available only while reading history. */
internal fun showJumpToLatest(following: Boolean, canScrollForward: Boolean, surfaceFocused: Boolean): Boolean =
    !following && canScrollForward && surfaceFocused

/** DC-07a: the list's final anchor is the initial index. A search target takes precedence. */
internal fun chatInitialListIndex(messageCount: Int, pending: Boolean, status: Boolean, searchIndex: Int): Int {
    if (searchIndex in 0 until messageCount) return searchIndex
    if (messageCount == 0 && !pending && !status) return 0
    val prompt = if (messageCount == 0 && !pending) 1 else 0
    return messageCount + prompt + (if (pending) 1 else 0) + (if (status) 1 else 0)
}
