package com.piyushdoorwar.ahaarly.data.db

/** CF-04a: check within the same transaction as the local change. */
internal class StaleProposalEdit : IllegalStateException("The proposal changed after opening.")

private fun openMessage(id: String?, message: ChatMessage?) =
    id != null && message != null && message.id == id && message.role == "assistant" && message.proposal_resolution == null

internal fun requireCurrentProposal(opened: FoodEntry, current: FoodEntry?, message: ChatMessage?) {
    if (opened.status != "proposed" || opened != current || !openMessage(opened.proposal_message_id, message))
        throw StaleProposalEdit()
}

internal fun requireCurrentProposal(opened: DrinkEntry, current: DrinkEntry?, message: ChatMessage?) {
    if (opened.status != DRINK_PROPOSED || opened != current || !openMessage(opened.proposalMessageId, message))
        throw StaleProposalEdit()
}
