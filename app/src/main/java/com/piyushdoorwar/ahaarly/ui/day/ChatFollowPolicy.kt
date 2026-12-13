package com.piyushdoorwar.ahaarly.ui.day

/** CS-01: only user scroll intent changes follow; layout growth is not user navigation. */
internal fun chatFollowAfterScroll(following: Boolean, towardHistory: Boolean, atEnd: Boolean): Boolean =
    if (towardHistory) false else atEnd || following
