package com.piyushdoorwar.ahaarly.ui.day

internal enum class ProposalEditOperation(val progress: String, val failure: String) {
    APPLY("Applying changes…", "Couldn't apply changes. Your edits are still here. Try again."),
    REMOVE("Removing…", "Couldn't remove this item. Try again."),
}

internal data class ProposalEditFailure(val message: String, val stale: Boolean = false)

internal data class ProposalEditFeedback(
    val operation: ProposalEditOperation? = null,
    val error: ProposalEditFailure? = null,
) {
    val busy get() = operation != null
    val canSubmit get() = !busy && error?.stale != true
    fun begin(next: ProposalEditOperation): ProposalEditFeedback =
        if (canSubmit) ProposalEditFeedback(operation = next) else this
    fun failed(failure: ProposalEditFailure): ProposalEditFeedback = ProposalEditFeedback(error = failure)
}
