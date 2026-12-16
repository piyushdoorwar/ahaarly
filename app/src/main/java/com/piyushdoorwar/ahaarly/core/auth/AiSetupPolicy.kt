package com.piyushdoorwar.ahaarly.core.auth

/** HA-70: hosted-AI introduction is per account, not per install. */
internal object HostedAiIntroPolicy {
    fun seen(account: SignedInAccount, localAccounts: Set<String>): Boolean =
        account.id in localAccounts || AuthConfig.NOTICE_HOSTED_AI in account.seenNotices
}
