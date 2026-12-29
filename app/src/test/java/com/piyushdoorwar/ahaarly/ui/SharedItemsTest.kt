package com.piyushdoorwar.ahaarly.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import com.piyushdoorwar.ahaarly.data.SharedInbox
import com.piyushdoorwar.ahaarly.data.SharedItems
import com.piyushdoorwar.ahaarly.core.chat.WayIn
import java.io.File
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
class SharedItemsTest {
    private val context = RuntimeEnvironment.getApplication()
    private fun photo(n: Int): Uri = Uri.parse("content://media/external/images/$n")
    private fun send(type: String?, change: Intent.() -> Unit = {}) = Intent(Intent.ACTION_SEND).setType(type).apply(change)

    @Test fun `DC-19 one photo, six photos and text are taken`() {
        val one = send("image/jpeg") { putExtra(Intent.EXTRA_STREAM, photo(1)) }.sharedItems(context)!!
        assertEquals(listOf(photo(1)), one.images)
        val six = Intent(Intent.ACTION_SEND_MULTIPLE).setType("image/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList((1..6).map(::photo)))
        assertEquals(6, six.sharedItems(context)!!.images.size)
        assertEquals("Paneer tikka", send("text/plain") { putExtra(Intent.EXTRA_TEXT, "Paneer tikka") }.sharedItems(context)!!.text)
    }

    @Test fun `SEC-18 files, links, our own files, other types and missing or wrong extras are ignored`() {
        val file = send("image/png") { putExtra(Intent.EXTRA_STREAM, Uri.parse("file:///data/secret.jpg")) }.sharedItems(context)!!
        assertTrue(file.refused && file.images.isEmpty())
        val own = send("image/png") { putExtra(Intent.EXTRA_STREAM, Uri.parse("content://${context.packageName}.photos/camera/x.jpg")) }.sharedItems(context)!!
        assertTrue(own.refused && own.images.isEmpty())
        assertNull(send("application/pdf") { putExtra(Intent.EXTRA_STREAM, photo(1)) }.sharedItems(context))
        assertNull(send("image/png").sharedItems(context))
        assertNull(send(null).sharedItems(context))
        assertNull(send("image/png") { putExtra(Intent.EXTRA_STREAM, "not a link") }.sharedItems(context))
        assertNull(send("text/plain") { putExtra(Intent.EXTRA_TEXT, "  ") }.sharedItems(context))
        assertNull(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).sharedItems(context))
    }

    @Test fun `DC-19 opening the app again from the recent apps shares nothing twice`() {
        assertNull(send("text/plain") { putExtra(Intent.EXTRA_TEXT, "Dal"); addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) }.sharedItems(context))
    }

    @Test fun `DC-19 shared items wait until they are taken, and a photo clean-up keeps them`() = runBlocking {
        val inbox = SharedInbox { if (it == photo(2)) throw IOException() else File("${it.lastPathSegment}.jpg") }
        inbox.receive(SharedItems("Dal", (1..6).map(::photo)))
        assertTrue(inbox.waiting.value)
        inbox.keepWhile { assertEquals(setOf("1.jpg", "3.jpg", "4.jpg"), it) }
        val item = inbox.take().single()
        assertEquals("Dal", item.text)
        assertTrue(item.leftOut && item.unreadable)
        assertFalse(inbox.waiting.value)
        assertTrue(inbox.take().isEmpty())
    }

    @Test fun `NV-18 four shortcuts open the app with their own action`() {
        publishShortcuts(context)
        val published = context.getSystemService(android.content.pm.ShortcutManager::class.java).dynamicShortcuts.sortedBy { it.rank }
        assertEquals(listOf("Log food", "Take photo", "Scan barcode", "Add water"), published.map { it.shortLabel.toString() })
        assertEquals(WayIn.shortcuts, published.map { WayIn.of(it.intent!!.action) })
    }
}
