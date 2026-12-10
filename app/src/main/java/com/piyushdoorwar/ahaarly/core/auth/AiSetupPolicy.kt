package com.piyushdoorwar.ahaarly.core.auth

/** ST-16–19: onboarding notice is per account, not per install or key. */
internal object AiSetupPolicy {
    const val API_KEYS_URL = "https://platform.claude.com/keys/api-keys"

    fun seen(account: SignedInAccount, localAccounts: Set<String>): Boolean =
        account.id in localAccounts || AuthConfig.NOTICE_AI_SETUP in account.seenNotices

    /** Call only for an explicitly staged send after the current screen saved a key. */
    fun resumeAfterSave(requestedSaveId: String?, verifiedSaveId: String?): Boolean =
        requestedSaveId != null && requestedSaveId == verifiedSaveId
}
