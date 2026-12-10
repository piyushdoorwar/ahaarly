package com.piyushdoorwar.ahaarly.core.chat

import kotlinx.coroutines.CancellationException

/** SR-02: only an explicit Stop carries user-visible partial text; never log this exception. */
internal class UserStoppedReply(val partial: String) : CancellationException("User stopped reply")
