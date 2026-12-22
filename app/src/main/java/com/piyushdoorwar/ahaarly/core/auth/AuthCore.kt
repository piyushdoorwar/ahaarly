package com.piyushdoorwar.ahaarly.core.auth

import com.piyushdoorwar.ahaarly.core.dashboard.DailyTargets
import com.piyushdoorwar.ahaarly.core.model.AboutMe
import java.net.URI
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

object AuthConfig {
    const val WEB_CLIENT_ID = "362336860135-t916ki1gq06j0uqjff09rs9fj1gvlcp0.apps.googleusercontent.com"
    const val ORIGIN_HOST = "ahaarly.com"
    const val BASE_URL = "https://$ORIGIN_HOST"
    const val NOTICE_NUTRITION_PROMPT = "nutrition_prompt_v1"
    const val NOTICE_QUICK_ENTRY = "quick_entry_v1"
    const val NOTICE_HOSTED_AI = "hosted_ai_intro_v1"
    const val REFRESH_INTERVAL_MS = 6L * 60L * 60L * 1000L
}

object AuthUrls {
    /** GA-05: app API calls target the Ahaarly HTTPS origin without credentials in URLs. */
    fun isAllowedApiUrl(url: String): Boolean = runCatching {
        val uri = URI(url)
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        if (uri.userInfo != null || uri.fragment != null) return false
        if (!uri.host.equals(AuthConfig.ORIGIN_HOST, ignoreCase = true)) return false
        if (uri.port != -1 && uri.port != 443) return false
        val rawPath = uri.rawPath ?: return false
        val allowedPath = rawPath.startsWith("/api/v1/") ||
            rawPath == "/api/credits" ||
            rawPath == "/api/credits/vouchers/redeem" ||
            rawPath == "/api/credits/terms" ||
            rawPath == "/api/credits/play/purchases"
        if (!allowedPath || rawPath.contains("..") || rawPath.contains("%2e", ignoreCase = true)) {
            return false
        }
        val query = uri.rawQuery
        query == null || (!query.contains("token", ignoreCase = true) && !query.contains("key", ignoreCase = true))
    }.getOrDefault(false)
}

@Serializable
data class GoogleSignInRequestPayload(
    val idToken: String, val cancelDeletion: Boolean = false, val startNew: Boolean = false,
    val deletionReference: String? = null, val expectedAccountId: String? = null,
)

@Serializable
data class DeletionReceipt(val reference: String, val requestedAt: String)

@Serializable
data class DeletionNotice(
    val error: String? = null, val reference: String? = null,
    val requestedAt: String? = null, val deletedAt: String? = null,
)

@Serializable
data class RemoteProfilePayload(
    val birthYear: Int? = null,
    val sex: String? = null,
    val goal: String? = null,
    val calorieTarget: Int? = null,
    val proteinTarget: Int? = null,
    val fluidsTarget: Int? = null,
    val stepsTarget: Int? = null,
    val notes: String? = null,
)

@Serializable
data class UpdateProfilePayload(
    val displayName: String? = null,
    val profile: RemoteProfilePayload? = null,
    val seenNotices: List<String>? = null,
)

@Serializable
data class RemoteUserSummary(
    val id: String,
    val email: String,
    val displayName: String,
    val pictureUrl: String? = null,
    val profile: RemoteProfilePayload? = null,
    val seenNotices: List<String> = emptyList(),
    val createdAt: String? = null,
    val lastSeenAt: String? = null,
    val googleSubjectHash: String? = null,
)

@Serializable
data class GoogleSignInResult(
    val sessionToken: String,
    val expiresAt: String,
    val isNewUser: Boolean,
    val user: RemoteUserSummary,
)

@Serializable
data class SignedInAccount(
    val id: String,
    val email: String,
    val displayName: String,
    val pictureUrl: String? = null,
    val seenNotices: Set<String> = emptySet(),
    val googleSubjectHash: String? = null,
) {
    companion object {
        fun from(user: RemoteUserSummary) = SignedInAccount(
            id = user.id,
            email = user.email,
            displayName = user.displayName,
            pictureUrl = user.pictureUrl,
            seenNotices = user.seenNotices.toSet(),
            googleSubjectHash = user.googleSubjectHash,
        )
    }
}

@Serializable
internal data class ApiErrorPayload(val error: String? = null, val accountId: String? = null, val position: Int? = null)

/** GA-10: a queue receipt is not an authentication credential. */
@Serializable
data class WaitlistReceipt(val accountId: String, val position: Int) {
    fun valid(): Boolean = position > 0 && runCatching { java.util.UUID.fromString(accountId).toString() == accountId }.getOrDefault(false)
}

object AuthCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
        explicitNulls = false
    }

    fun encodeGoogleSignIn(idToken: String, cancelDeletion: Boolean = false, startNew: Boolean = false,
        reference: String? = null, expectedAccountId: String? = null): String =
        json.encodeToString(GoogleSignInRequestPayload(idToken, cancelDeletion, startNew, reference, expectedAccountId))

    fun decodeDeletionReceipt(body: String): DeletionReceipt = json.decodeFromString(body)
    fun decodeDeletionNotice(body: String?): DeletionNotice? = body?.let {
        runCatching { json.decodeFromString<DeletionNotice>(it) }.getOrNull()
            ?.takeIf { notice -> notice.reference != null &&
                notice.error in setOf("deletion_pending", "account_deleted") }
    }

    fun decodeWaitlist(body: String?): WaitlistReceipt? = runCatching {
        val error = json.decodeFromString<ApiErrorPayload>(requireNotNull(body))
        if (error.error != "waitlisted") null else WaitlistReceipt(requireNotNull(error.accountId), requireNotNull(error.position)).takeIf { it.valid() }
    }.getOrNull()

    fun decodeGoogleSignIn(body: String): GoogleSignInResult =
        json.decodeFromString(body)

    fun decodeUserSummary(body: String): RemoteUserSummary =
        json.decodeFromString(body)

    fun encodeProfileUpdate(update: UpdateProfilePayload): String =
        json.encodeToString(update)

    fun decodeErrorCode(body: String?): String? =
        body?.takeIf(String::isNotBlank)?.let {
            runCatching { json.decodeFromString<ApiErrorPayload>(it).error }.getOrNull()
        }
}

data class HydratedLocalProfile(
    val profileName: String,
    val aboutMe: AboutMe,
    val targets: DailyTargets,
    val nutritionPromptSeen: Boolean,
) {
    val hasLocalCustomizations: Boolean
        get() = profileName.isNotBlank() ||
            aboutMe != AboutMe() ||
            targets != DailyTargets() ||
            nutritionPromptSeen
}

object AuthPolicy {
    /** GA-08: the first verified user claims the device library. */
    fun canUseLocalLibrary(ownerId: String?, verifiedId: String): Boolean =
        verifiedId.isNotBlank() && (ownerId == null || ownerId == verifiedId)

    /** GA-L8: never rebind an old library using a different or unverified subject. */
    fun canRebindLocalLibrary(ownerId: String?, verifiedId: String, ownerHash: String?, verifiedHash: String?): Boolean =
        ownerId != null && ownerId != verifiedId && verifiedId.isNotBlank() &&
            ownerHash != null && ownerHash.matches(Regex("[0-9a-f]{64}")) && ownerHash == verifiedHash

    /** GA-06: refresh /api/v1/me at most every 6 hours on resume, or if clock moved backward. */
    fun isRefreshDue(lastCheckedEpochMs: Long?, nowEpochMs: Long): Boolean =
        lastCheckedEpochMs == null ||
            nowEpochMs < lastCheckedEpochMs ||
            nowEpochMs - lastCheckedEpochMs >= AuthConfig.REFRESH_INTERVAL_MS

    /** GA-06: only authoritative 401/403 clear the local session; offline/5xx/429 keep the user signed in. */
    fun isAuthoritativeSignOutStatus(statusCode: Int): Boolean =
        statusCode == 401 || statusCode == 403

    /** GA-06: hydrate blank local profile fields from server without overwriting existing local values. */
    fun mergeRemoteIntoLocal(
        local: HydratedLocalProfile,
        remote: RemoteUserSummary,
    ): HydratedLocalProfile {
        val rp = remote.profile
        // CG-20: the calorie mode and the Profile weight and height are local only and kept as they are.
        val mergedAbout = local.aboutMe.copy(
            birthYear = local.aboutMe.birthYear ?: rp?.birthYear,
            sex = local.aboutMe.sex ?: rp?.sex?.takeIf { it in AboutMe.SEXES },
            goal = local.aboutMe.goal ?: rp?.goal?.takeIf { it in AboutMe.GOALS },
            calorieTarget = local.aboutMe.calorieTarget ?: rp?.calorieTarget,
            proteinTarget = local.aboutMe.proteinTarget ?: rp?.proteinTarget,
            notes = local.aboutMe.notes.ifBlank { rp?.notes?.trim().orEmpty() },
            foodPreferences = local.aboutMe.foodPreferences,
        )
        // CG-12: an Automatic goal keeps today's worked-out number; a Fixed one takes the typed target.
        val automatic = mergedAbout.automaticCalories
        val localFixed = local.targets.calories.takeIf { !local.targets.caloriesAutomatic }
        // PT-21: an Automatic protein target likewise keeps today's worked-out number.
        val automaticProtein = mergedAbout.automaticProtein
        val mergedTargets = DailyTargets(
            calories = if (automatic) local.targets.calories.takeIf { local.targets.caloriesAutomatic }
                else localFixed ?: mergedAbout.calorieTarget,
            caloriesAutomatic = automatic && local.targets.caloriesAutomatic && local.targets.calories != null,
            protein = if (automaticProtein) local.targets.protein.takeIf { local.targets.proteinAutomatic }
                else local.targets.protein.takeIf { !local.targets.proteinAutomatic } ?: mergedAbout.proteinTarget,
            proteinAutomatic = automaticProtein && local.targets.proteinAutomatic && local.targets.protein != null,
            fluids = local.targets.fluids ?: rp?.fluidsTarget,
            steps = local.targets.steps ?: rp?.stepsTarget,
        )
        return HydratedLocalProfile(
            profileName = local.profileName.ifBlank { remote.displayName.trim() },
            aboutMe = mergedAbout,
            targets = mergedTargets,
            nutritionPromptSeen = local.nutritionPromptSeen ||
                AuthConfig.NOTICE_NUTRITION_PROMPT in remote.seenNotices,
        )
    }

    fun toUpdatePayload(
        profileName: String,
        aboutMe: AboutMe,
        fluidsTarget: Int?,
        stepsTarget: Int?,
        seenNotices: Set<String>,
    ): UpdateProfilePayload = UpdateProfilePayload(
        displayName = profileName.trim().takeIf(String::isNotEmpty),
        profile = RemoteProfilePayload(
            birthYear = aboutMe.birthYear,
            sex = aboutMe.sex,
            goal = aboutMe.goal,
            calorieTarget = aboutMe.calorieTarget,
            proteinTarget = aboutMe.proteinTarget,
            fluidsTarget = fluidsTarget,
            stepsTarget = stepsTarget,
            notes = aboutMe.notes.trim().takeIf(String::isNotEmpty),
        ),
        seenNotices = seenNotices.sorted().takeIf(List<String>::isNotEmpty),
    )
}
