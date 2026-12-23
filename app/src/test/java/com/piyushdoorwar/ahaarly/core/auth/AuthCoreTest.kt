package com.piyushdoorwar.ahaarly.core.auth

import com.piyushdoorwar.ahaarly.core.dashboard.DailyTargets
import com.piyushdoorwar.ahaarly.core.model.AboutMe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthCoreTest {

    // GA-05
    @Test fun `GA-L8 rebind requires the same verified Google subject and a different account ID`() {
        val same = "a".repeat(64)
        assertTrue(AuthPolicy.canRebindLocalLibrary("old", "new", same, same))
        assertFalse(AuthPolicy.canRebindLocalLibrary("old", "new", same, "b".repeat(64)))
        assertFalse(AuthPolicy.canRebindLocalLibrary("old", "new", null, same))
        assertFalse(AuthPolicy.canRebindLocalLibrary("old", "old", same, same))
    }

    @Test fun `GA-08 the local library belongs to the first verified account`() {
        assertTrue(AuthPolicy.canUseLocalLibrary(null, "first-account"))
        assertTrue(AuthPolicy.canUseLocalLibrary("first-account", "first-account"))
        assertFalse(AuthPolicy.canUseLocalLibrary("first-account", "different-account"))
        assertFalse(AuthPolicy.canUseLocalLibrary(null, ""))
    }

    @Test fun `GA-05 only first-party HTTPS app API routes without query tokens are allowed`() {
        assertTrue(AuthUrls.isAllowedApiUrl("https://ahaarly.com/api/v1/auth/google"))
        assertTrue(AuthUrls.isAllowedApiUrl("https://ahaarly.com/api/v1/me"))
        assertTrue(AuthUrls.isAllowedApiUrl("https://ahaarly.com/api/v1/products/01234567890128"))
        assertTrue(AuthUrls.isAllowedApiUrl("https://ahaarly.com/api/credits"))
        assertTrue(AuthUrls.isAllowedApiUrl("https://ahaarly.com/api/credits/vouchers/redeem"))
        // BL-14, BL-17: Terms acceptance before a purchase, and the purchase send.
        assertTrue(AuthUrls.isAllowedApiUrl("https://ahaarly.com/api/credits/terms"))
        assertTrue(AuthUrls.isAllowedApiUrl("https://ahaarly.com/api/credits/play/purchases"))
        assertFalse(AuthUrls.isAllowedApiUrl("https://ahaarly.com/api/credits/play/purchases/other"))
        assertFalse(AuthUrls.isAllowedApiUrl("https://ahaarly.com/api/play/rtdn"))
        assertFalse(AuthUrls.isAllowedApiUrl("https://ahaarly.com/api/credits/other"))
        assertFalse(AuthUrls.isAllowedApiUrl("https://ahaarly.com/api/credits/vouchers/redeem/other"))
        assertFalse(AuthUrls.isAllowedApiUrl("http://ahaarly.com/api/v1/auth/google"))
        assertFalse(AuthUrls.isAllowedApiUrl("https://evil.example/api/v1/auth/google"))
        assertFalse(AuthUrls.isAllowedApiUrl("https://user@ahaarly.com/api/v1/me"))
        assertFalse(AuthUrls.isAllowedApiUrl("https://ahaarly.com/api/v1/../admin"))
        assertFalse(AuthUrls.isAllowedApiUrl("https://ahaarly.com/api/v1/%2e%2e/admin"))
        assertFalse(AuthUrls.isAllowedApiUrl("https://ahaarly.com/latest.json"))
        assertFalse(AuthUrls.isAllowedApiUrl("https://ahaarly.com/api/v1/me?token=secret"))
        assertFalse(AuthUrls.isAllowedApiUrl("not a url"))
    }

    // GA-05
    @Test fun `GA-05 sign-in codec parses backend session response and ignores unknown keys`() {
        val raw = """
            {
              "sessionToken": "session_token_abc123_long_enough_for_ahaarly",
              "expiresAt": "2027-03-07T12:00:00Z",
              "isNewUser": false,
              "extraFutureKey": true,
              "user": {
                "id": "550e8400-e29b-41d4-a716-446655440000",
                "email": "asha@example.com",
                "displayName": "Asha",
                "profile": {
                  "birthYear": 1995,
                  "sex": "female",
                  "goal": "maintain",
                  "calorieTarget": 2000,
                  "proteinTarget": 110,
                  "fluidsTarget": 2500,
                  "stepsTarget": 9000,
                  "notes": "Vegetarian"
                },
                "seenNotices": ["welcome_v1", "nutrition_prompt_v1"]
              }
            }
        """.trimIndent()
        val parsed = AuthCodec.decodeGoogleSignIn(raw)
        assertFalse(parsed.isNewUser)
        assertEquals("asha@example.com", parsed.user.email)
        assertEquals(2000, parsed.user.profile?.calorieTarget)
        assertEquals(listOf("welcome_v1", "nutrition_prompt_v1"), parsed.user.seenNotices)
        assertEquals("account_disabled", AuthCodec.decodeErrorCode("""{"error":"account_disabled"}"""))
        assertNull(AuthCodec.decodeErrorCode("not json"))
    }

    // GA-06
    @Test fun `GA-06 refresh policy and authoritative sign-out status preserve offline resilience`() {
        val now = 1_000_000_000L
        assertTrue(AuthPolicy.isRefreshDue(null, now))
        assertFalse(AuthPolicy.isRefreshDue(now - AuthConfig.REFRESH_INTERVAL_MS + 1, now))
        assertTrue(AuthPolicy.isRefreshDue(now - AuthConfig.REFRESH_INTERVAL_MS, now))
        assertTrue("clock moved backward", AuthPolicy.isRefreshDue(now + 60_000L, now))

        assertTrue(AuthPolicy.isAuthoritativeSignOutStatus(401))
        assertTrue(AuthPolicy.isAuthoritativeSignOutStatus(403))
        assertFalse(AuthPolicy.isAuthoritativeSignOutStatus(429))
        assertFalse(AuthPolicy.isAuthoritativeSignOutStatus(500))
        assertFalse(AuthPolicy.isAuthoritativeSignOutStatus(503))
    }

    // GA-06
    @Test fun `GA-06 returning user hydration fills blank local fields without overwriting local edits`() {
        val remote = RemoteUserSummary(
            id = "u1",
            email = "asha@example.com",
            displayName = "Asha Rao",
            profile = RemoteProfilePayload(
                birthYear = 1995,
                sex = "female",
                goal = "maintain",
                calorieTarget = 2000,
                proteinTarget = 110,
                fluidsTarget = 2500,
                stepsTarget = 9000,
                notes = "Home-cooked meals",
            ),
            seenNotices = listOf(AuthConfig.NOTICE_NUTRITION_PROMPT),
        )

        val freshInstall = HydratedLocalProfile(
            profileName = "",
            aboutMe = AboutMe(),
            targets = DailyTargets(),
            nutritionPromptSeen = false,
        )
        assertFalse(freshInstall.hasLocalCustomizations)
        val hydrated = AuthPolicy.mergeRemoteIntoLocal(freshInstall, remote)
        assertEquals("Asha Rao", hydrated.profileName)
        assertEquals(1995, hydrated.aboutMe.birthYear)
        assertEquals("female", hydrated.aboutMe.sex)
        assertEquals(2000, hydrated.targets.calories)
        assertEquals(2500, hydrated.targets.fluids)
        assertEquals(9000, hydrated.targets.steps)
        assertTrue(hydrated.nutritionPromptSeen)

        val dietary = com.piyushdoorwar.ahaarly.core.model.FoodPreferences(allergies = setOf("peanuts"), country = "IN")
        val editedLocally = HydratedLocalProfile(
            profileName = "Asha",
            aboutMe = AboutMe(calorieTarget = 1850, notes = "Low sugar", foodPreferences = dietary),
            targets = DailyTargets(calories = 1850, fluids = 3000),
            nutritionPromptSeen = false,
        )
        assertTrue(editedLocally.hasLocalCustomizations)
        val preserved = AuthPolicy.mergeRemoteIntoLocal(editedLocally, remote)
        assertEquals("Asha", preserved.profileName)
        assertEquals(1850, preserved.aboutMe.calorieTarget)
        assertEquals("Low sugar", preserved.aboutMe.notes)
        assertEquals(dietary, preserved.aboutMe.foodPreferences)
        assertEquals(3000, preserved.targets.fluids)
        assertEquals(9000, preserved.targets.steps)
        assertTrue(preserved.nutritionPromptSeen)

        val outbound = AuthPolicy.toUpdatePayload(
            profileName = preserved.profileName,
            aboutMe = preserved.aboutMe,
            fluidsTarget = preserved.targets.fluids,
            stepsTarget = preserved.targets.steps,
            seenNotices = setOf(AuthConfig.NOTICE_NUTRITION_PROMPT),
        )
        assertFalse(kotlinx.serialization.json.Json.encodeToString(outbound).contains("peanuts"))
        assertEquals("Asha", outbound.displayName)
        assertEquals(1850, outbound.profile?.calorieTarget)
        assertEquals(3000, outbound.profile?.fluidsTarget)
        assertEquals(listOf(AuthConfig.NOTICE_NUTRITION_PROMPT), outbound.seenNotices)
    }

    @Test fun `CG-20 profile sync payload has no weight, height, mode or automatic value`() {
        val about = AboutMe(birthYear = 1996, sex = "male", goal = "lose", calorieTarget = 2100,
            calorieMode = "automatic", weightKg = 75.4, weightSavedAt = 1_700_000_000_000, heightCm = 175.5,
            heightSavedAt = 1_700_000_000_000)
        val outbound = AuthPolicy.toUpdatePayload("Asha", about, fluidsTarget = 2500, stepsTarget = 8000, seenNotices = emptySet())
        val json = kotlinx.serialization.json.Json.encodeToString(outbound)
        listOf("weight", "height", "75.4", "175.5", "automatic", "mode", "1940").forEach {
            assertFalse(it, json.contains(it, ignoreCase = true))
        }
        assertEquals(2100, outbound.profile?.calorieTarget)
    }

    @Test fun `CG-20 hydration keeps the local mode, weight and height and today's automatic goal`() {
        val remote = RemoteUserSummary(id = "u1", email = "a@example.com", displayName = "Asha",
            profile = RemoteProfilePayload(calorieTarget = 2000, sex = "female"))
        val local = HydratedLocalProfile("", AboutMe(calorieMode = "automatic", proteinMode = "automatic", weightKg = 60.0, weightSavedAt = 5, heightCm = 160.0),
            DailyTargets(calories = 1560, caloriesAutomatic = true), nutritionPromptSeen = false)
        val merged = AuthPolicy.mergeRemoteIntoLocal(local, remote)
        assertEquals("automatic", merged.aboutMe.calorieMode)
        assertEquals(60.0, merged.aboutMe.weightKg!!, 0.0)
        assertEquals(160.0, merged.aboutMe.heightCm!!, 0.0)
        assertEquals(2000, merged.aboutMe.calorieTarget)
        assertEquals(DailyTargets(calories = 1560, caloriesAutomatic = true), merged.targets)
    }

    @Test fun `CG-12 hydration on a fresh install with a remote target stays Fixed with that number`() {
        val remote = RemoteUserSummary(id = "u1", email = "a@example.com", displayName = "Asha",
            profile = RemoteProfilePayload(calorieTarget = 2000))
        val merged = AuthPolicy.mergeRemoteIntoLocal(HydratedLocalProfile("", AboutMe(), DailyTargets(), false), remote)
        assertEquals("fixed", merged.aboutMe.mode)
        assertEquals(DailyTargets(calories = 2000), merged.targets)
        val none = AuthPolicy.mergeRemoteIntoLocal(HydratedLocalProfile("", AboutMe(), DailyTargets(), false),
            remote.copy(profile = RemoteProfilePayload()))
        assertEquals("automatic", none.aboutMe.mode)
        assertNull(none.targets.calories)
    }
}
