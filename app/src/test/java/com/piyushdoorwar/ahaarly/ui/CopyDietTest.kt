package com.piyushdoorwar.ahaarly.ui

import com.piyushdoorwar.ahaarly.ui.day.attachmentCreditNoteVisible
import com.piyushdoorwar.ahaarly.ui.settings.BACKUP_FILE_NOTE
import com.piyushdoorwar.ahaarly.ui.settings.BACKUP_NOTE
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** UC-22 / UC-09 / ON-17 / BK-28: removed sentences stay removed from the app's string literals. */
class CopyDietTest {
    private val removed = listOf(
        "Nutrition estimates can be wrong and are not medical advice.",
        "Your food log, chats and photos stay on this phone",
        "Next: a few permissions",
        "Android asks for each one in turn.",
        "You can change this later in Settings > Backup.",
        "New accounts start with none.",
        "Here is where things stand.",
        "Credits are Ahaarly's unit and have no cash value.",
        "Existing notes retained; edits have a 300-character limit.",
        "Hosted AI credentials are not included.",
        "Your hosted AI credentials are managed by Ahaarly",
        "Hosted AI balance",
    )

    // The Terms and privacy pages are exempt (UC-22).
    private val exempt = setOf("PrivacyActivity.kt")

    private fun literals(): List<Pair<String, String>> =
        File("src/main/java/com/piyushdoorwar/ahaarly").walkTopDown()
            .filter { it.extension == "kt" && it.name !in exempt }
            .flatMap { file -> Regex("\"([^\"\\n]*)\"").findAll(file.readText()).map { file.name to it.groupValues[1] } }
            .toList()

    @Test fun `UC-22 ON-17 removed sentences do not appear in app strings`() {
        val strings = literals()
        assertTrue(strings.size > 100)
        for (sentence in removed) {
            val hits = strings.filter { (_, text) -> text.contains(sentence) }.map { it.first }
            assertEquals("\"$sentence\" is still in $hits", emptyList<String>(), hits)
        }
    }

    @Test fun `UC-09 no app string says hosted AI`() {
        val hits = literals().filter { (_, text) -> text.contains("hosted ai", ignoreCase = true) }
        assertEquals(emptyList<Pair<String, String>>(), hits)
    }

    @Test fun `BK-28 one backup note and a plain export line`() {
        assertEquals(
            "Changes back up automatically within minutes when online, on mobile data too after the first backup. " +
                "Up to five restore points are kept. Ahaarly adds no encryption to backups.", BACKUP_NOTE)
        assertEquals("Chats, saved foods, entries and profile in one JSON file.", BACKUP_FILE_NOTE)
    }

    @Test fun `UC-22 attachment sheet credit note shows only with no usable credits`() {
        assertFalse(attachmentCreditNoteVisible(null))
        assertFalse(attachmentCreditNoteVisible(12))
        assertTrue(attachmentCreditNoteVisible(0))
        assertTrue(attachmentCreditNoteVisible(-1))
    }
}
