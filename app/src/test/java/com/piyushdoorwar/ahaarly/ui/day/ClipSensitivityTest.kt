package com.piyushdoorwar.ahaarly.ui.day

import android.app.Application
import android.content.ClipDescription
import android.content.ClipboardManager
import android.text.InputType
import android.view.inputmethod.EditorInfo
import com.piyushdoorwar.ahaarly.ui.components.askNotToLearn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
class ClipSensitivityTest {
    private fun flagged(description: ClipDescription?) =
        description?.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE) ?: false

    @Test fun `SEC-15 a copied message or log is marked sensitive`() {
        val context = RuntimeEnvironment.getApplication()
        assertTrue(copyToClipboard(context, "Invented soup, 95 kcal"))
        val clip = context.getSystemService(ClipboardManager::class.java).primaryClip!!
        assertEquals("Invented soup, 95 kcal", clip.getItemAt(0).text.toString())
        assertTrue(flagged(clip.description))
    }

    @Test fun `SEC-15 the deletion reference is not marked`() {
        assertFalse(flagged(ahaarlyClip("invented-reference", sensitive = false).description))
    }

    @Test fun `SEC-15 the voucher field asks for no suggestions, autocorrect or learning`() {
        val info = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            imeOptions = EditorInfo.IME_ACTION_DONE
        }
        info.askNotToLearn()
        assertEquals(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or
            InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS, info.inputType)
        assertEquals(EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING, info.imeOptions)
    }
}
