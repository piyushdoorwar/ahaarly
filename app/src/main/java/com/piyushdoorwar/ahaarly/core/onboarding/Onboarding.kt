package com.piyushdoorwar.ahaarly.core.onboarding

import kotlinx.serialization.Serializable

/** Spec 39: the six onboarding steps, in order. Terms comes before the account exists (ON-04). */
enum class OnboardingStep(val label: String) {
    TERMS("Terms"), WELCOME("Welcome"), PERMISSIONS("Permissions"), BACKUP("Backup"), CREDITS("Credits"), DONE("Done");

    val number: Int get() = ordinal + 1
}

/** ON-03: how a finished step is recorded. A skipped step is never shown as a tick. */
@Serializable
enum class StepMark { DONE, SKIPPED }

/** ON-03: what the stepper draws for each step. */
enum class StepState { PENDING, CURRENT, DONE, SKIPPED }

/** ON-06: the three requests on the Permissions step, in the order they are asked. */
enum class OnboardingPermission(val title: String, val reason: String) {
    HEALTH_CONNECT("Health Connect", "Saves what you approve, shows your activity, and lets Claude use it when you ask."),
    CAMERA("Camera", "Photos of food and labels, and barcodes."),
    MICROPHONE("Microphone", "Say what you ate instead of typing."),
}

@Serializable
enum class PermissionResult { NOT_ASKED, ALLOWED, DENIED }

/** ON-06: what a row shows. UNAVAILABLE is derived (Health Connect missing, ON-09), never stored. */
enum class PermissionStatus(val label: String) {
    NOT_ASKED("Not asked"), ALLOWED("Allowed"), DENIED("Skipped"), UNAVAILABLE("Not available")
}

@Serializable
enum class BackupResult { NOT_ASKED, ON, RESTORED }

data class PermissionRow(val permission: OnboardingPermission, val status: PermissionStatus, val blocked: Boolean = false) {
    val label: String get() = status.label
}

data class PermissionAction(val label: String, val queue: List<OnboardingPermission>)

/** ON-13: facts read from the system for an install that is already set up. */
data class SatisfiedFacts(
    val granted: Set<OnboardingPermission> = emptySet(),
    val driveConnected: Boolean = false,
    /** ON-11: permissions the system says hold nothing at all. An unreadable one is in neither set. */
    val revoked: Set<OnboardingPermission> = emptySet(),
)

data class DoneLine(val label: String, val on: Boolean, val text: String)

/** ON-04: the Terms step gate. Scroll to the end first, then tick, then agree. */
data class TermsGate(
    val read: Boolean = false,
    val checked: Boolean = false,
    val pending: Boolean = false,
    val error: String = "",
) {
    val checkEnabled: Boolean get() = read && !pending
    val agreeEnabled: Boolean get() = read && checked && !pending
    val label: String get() = if (pending) "Agreeing…" else if (error.isNotEmpty()) "Retry" else "Agree and continue"
    val reason: String
        get() = when {
            pending -> "Recording your agreement…"
            !read -> "Scroll to the end of the Terms first."
            !checked -> TICK_REASON
            else -> error
        }

    companion object { const val TICK_REASON = "Tick the box to continue." }
}

/**
 * ON-01..ON-14: the setup's progress. Plain data, kept in local DataStore only; it is never part of the
 * profile sync or a backup (ON-01). Every function returns a new value.
 */
@Serializable
data class OnboardingProgress(
    val step: OnboardingStep = OnboardingStep.TERMS,
    val marks: Map<OnboardingStep, StepMark> = emptyMap(),
    val permissions: Map<OnboardingPermission, PermissionResult> = emptyMap(),
    val backup: BackupResult = BackupResult.NOT_ASKED,
    val creditsRedeemed: Boolean = false,
    /** BL-11: the credits that ticked the step came from a Google Play purchase (the later of the two decides). */
    val creditsPurchased: Boolean = false,
    val finished: Boolean = false,
    /** ON-11: Android will not show these dialogs again. A hint only; a system grant overrides it. */
    val blocked: Set<OnboardingPermission> = emptySet(),
    /** ON-14: the account already holds credits, so the setup does not say there are none. */
    val creditsAvailable: Boolean = false,
    /** ON-14: this is a replay from Settings > Permissions. */
    val rerun: Boolean = false,
) {
    /** BL-11, ON-08: credits were added by a purchase grant ([byPurchase]) or a voucher; the later one decides. */
    fun creditsAdded(byPurchase: Boolean): OnboardingProgress = copy(creditsRedeemed = true, creditsPurchased = byPurchase)

    /** BL-11, ON-08: the Credits step's status line once credits were added, or null before. */
    val creditsAddedLine: String?
        get() = when {
            !creditsRedeemed -> null
            creditsPurchased -> "Credits added."
            else -> "Voucher redeemed. Credits added."
        }

    fun stepStates(): List<Pair<OnboardingStep, StepState>> = OnboardingStep.entries.map {
        it to when {
            it == step -> StepState.CURRENT
            marks[it] == StepMark.DONE -> StepState.DONE
            marks[it] == StepMark.SKIPPED -> StepState.SKIPPED
            else -> StepState.PENDING
        }
    }

    /** ON-03: the words TalkBack reads when a step opens. Never drawn on screen. */
    fun announcement(): String = "Step ${step.number} of ${OnboardingStep.entries.size}, ${step.label}"

    fun advance(mark: StepMark): OnboardingProgress =
        copy(marks = marks + (step to mark), step = OnboardingStep.entries[minOf(step.ordinal + 1, OnboardingStep.entries.lastIndex)])

    /** ON-10: Back never reaches Terms (already accepted) and Done has no step to return from. */
    fun canGoBack(): Boolean = step.ordinal >= OnboardingStep.PERMISSIONS.ordinal

    fun goBack(): OnboardingProgress = if (canGoBack()) copy(step = OnboardingStep.entries[step.ordinal - 1]) else this

    fun finish(): OnboardingProgress = copy(marks = marks + (OnboardingStep.DONE to StepMark.DONE), finished = true)

    fun result(permission: OnboardingPermission): PermissionResult = permissions[permission] ?: PermissionResult.NOT_ASKED

    fun withResult(permission: OnboardingPermission, result: PermissionResult): OnboardingProgress =
        copy(permissions = permissions + (permission to result))

    fun permissionRows(healthAvailable: Boolean): List<PermissionRow> = OnboardingPermission.entries.map {
        val status = when {
            it == OnboardingPermission.HEALTH_CONNECT && !healthAvailable -> PermissionStatus.UNAVAILABLE
            else -> when (result(it)) {
                PermissionResult.NOT_ASKED -> PermissionStatus.NOT_ASKED
                PermissionResult.ALLOWED -> PermissionStatus.ALLOWED
                PermissionResult.DENIED -> PermissionStatus.DENIED
            }
        }
        PermissionRow(it, status, status == PermissionStatus.DENIED && it in blocked)
    }

    /** ON-06: what Allow all asks, in order. Allowed, skipped and unavailable rows are not asked again. */
    fun permissionQueue(healthAvailable: Boolean): List<OnboardingPermission> =
        permissionRows(healthAvailable).filter { it.status == PermissionStatus.NOT_ASKED }.map { it.permission }

    fun permissionAction(healthAvailable: Boolean): PermissionAction {
        val queue = permissionQueue(healthAvailable)
        return PermissionAction(if (queue.isEmpty()) "Continue" else "Allow all", queue)
    }

    fun anyPermissionAllowed(): Boolean = permissions.values.any { it == PermissionResult.ALLOWED }

    /** ON-13: an install that already satisfies a step starts it as done. */
    fun preSatisfy(facts: SatisfiedFacts): OnboardingProgress {
        var next = this
        for (permission in facts.granted) next = next.withResult(permission, PermissionResult.ALLOWED)
        if (facts.driveConnected && next.backup == BackupResult.NOT_ASKED) next = next.copy(backup = BackupResult.ON)
        return next
    }

    /** ON-11, ON-14: what the system says now wins over the local record. */
    fun withSystemState(facts: SatisfiedFacts): OnboardingProgress {
        var next = preSatisfy(facts.copy(driveConnected = false)).copy(blocked = blocked - facts.granted)
        for (permission in facts.revoked) if (next.result(permission) == PermissionResult.ALLOWED) {
            next = next.withResult(permission, PermissionResult.NOT_ASKED)
        }
        return next
    }

    /**
     * ON-11: the answer to one request. Android stops asking after a second refusal: a refusal that follows one
     * (on record, or a rationale Android offered before asking) and leaves no rationale is permanent.
     */
    fun answered(
        permission: OnboardingPermission, granted: Boolean,
        rationaleBefore: Boolean = false, rationaleAfter: Boolean = false,
    ): OnboardingProgress {
        val permanent = !granted && !rationaleAfter &&
            (rationaleBefore || result(permission) == PermissionResult.DENIED)
        return withResult(permission, if (granted) PermissionResult.ALLOWED else PermissionResult.DENIED)
            .copy(blocked = if (permanent) blocked + permission else blocked - permission)
    }

    /**
     * ON-14: Run setup again replays steps 2 to 6 from what is true now. Terms is not repeated. Only progress
     * changes here; no permission, switch, backup or credit is touched.
     */
    fun runAgain(facts: SatisfiedFacts): OnboardingProgress = withSystemState(facts).copy(
        step = OnboardingStep.WELCOME,
        marks = mapOf(OnboardingStep.TERMS to StepMark.DONE),
        backup = if (facts.driveConnected) BackupResult.ON else BackupResult.NOT_ASKED,
        creditsRedeemed = false, creditsPurchased = false, creditsAvailable = false,
        finished = false, rerun = true,
    )

    /**
     * ON-06, ON-14: the Health Connect grants whose switches a request turns on. The first setup turns on all that
     * is granted. A replayed setup and Settings > Permissions turn on only what the request added to [before], so a
     * switch turned off earlier stays off; with [before] unknown they turn on nothing.
     */
    fun <T> healthGrantsToTurnOn(granted: Set<T>, before: Set<T>?): Set<T> = when {
        !rerun && !finished -> granted
        before == null -> emptySet()
        else -> granted - before
    }

    /** ON-13: the first step an already signed-in install still has to see. Terms is already accepted. */
    fun startingAfterTerms(): OnboardingProgress =
        copy(step = OnboardingStep.WELCOME, marks = marks + (OnboardingStep.TERMS to StepMark.DONE))

    fun doneSummary(healthAvailable: Boolean): List<DoneLine> {
        val rows = permissionRows(healthAvailable)
        val allowed = rows.count { it.status == PermissionStatus.ALLOWED }
        val backupOn = backup == BackupResult.ON || backup == BackupResult.RESTORED
        return listOf(
            DoneLine("Permissions", allowed > 0,
                if (allowed > 0) "$allowed of ${rows.size} allowed" else "Skipped. Asked when first used."),
            DoneLine("Google Drive backup", backupOn, if (backupOn) "On" else "Off. Turn on in Settings > Backup."),
            DoneLine("Credits", creditsRedeemed || creditsAvailable, when {
                creditsRedeemed -> "Voucher redeemed"
                creditsAvailable -> "You have credits."
                else -> "None yet. Add in Settings > Credits."
            }),
        )
    }

    companion object {
        /** ON-08: how long the Credits step waits for the account and credits sync before it gives up calmly. */
        const val CREDITS_WAIT_MS = 10_000L

        /** ON-08 copy. */
        const val CREDITS_UNAVAILABLE = "Couldn't load credits. You can check later in Settings."
    }
}
