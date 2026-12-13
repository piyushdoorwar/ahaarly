package com.piyushdoorwar.ahaarly.ui.settings

import org.junit.Assert.*
import org.junit.Test

class PreferenceWriteFeedbackTest {
    @Test fun ST_21_serializes_writes_and_retains_independent_failures() {
        val idle = PreferenceWriteFeedback()
        val started = idle.start(SettingsPreference.GLASS_SIZE)
        assertEquals(SettingsPreference.GLASS_SIZE, started.active)
        assertFalse(started.canEdit(SettingsPreference.PHOTO_RETENTION))
        assertEquals(started, started.start(SettingsPreference.PHOTO_RETENTION))
        val failure = started.fail(SettingsPreference.GLASS_SIZE)
        assertTrue(failure.canEdit(SettingsPreference.GLASS_SIZE))
        assertNotNull(failure.failures[SettingsPreference.GLASS_SIZE])
        val another = failure.start(SettingsPreference.PHOTO_RETENTION).succeed(SettingsPreference.PHOTO_RETENTION)
        assertNotNull(another.failures[SettingsPreference.GLASS_SIZE])
        val retry = another.start(SettingsPreference.GLASS_SIZE, retry = true)
        assertEquals(idle, retry.succeed(SettingsPreference.GLASS_SIZE))
    }

    @Test fun LI_14_ST_21_label_insights_retry_does_not_require_cleanup() {
        val key = SettingsPreference.LABEL_INSIGHTS
        val failure = PreferenceWriteFeedback().start(key).fail(key)
        assertFalse(failure.failures.getValue(key).cleanupPending)
        assertTrue(failure.canEdit(key))
        assertEquals(PreferenceWriteFeedback(), failure.start(key, retry = true).succeed(key))
    }

    @Test fun ST_21_persisted_opt_out_blocks_reenable_until_cleanup_succeeds() {
        val key = SettingsPreference.CATALOG_SHARING
        val failure = PreferenceWriteFeedback().start(key).persisted(key).fail(key)
        assertTrue(failure.failures.getValue(key).cleanupPending)
        assertFalse(failure.canEdit(key))
        assertTrue(failure.canEdit(SettingsPreference.GLASS_SIZE))
        assertEquals(failure, failure.start(key))
        val retry = failure.start(key, retry = true)
        assertTrue(retry.optOutPersisted)
        val failedAgain = retry.fail(key)
        assertFalse(failedAgain.canEdit(key))
        assertTrue(failedAgain.start(key, retry = true).succeed(key).canEdit(key))
    }
}
