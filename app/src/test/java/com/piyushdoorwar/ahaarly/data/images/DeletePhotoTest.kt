package com.piyushdoorwar.ahaarly.data.images

import android.app.Application
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.After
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
class DeletePhotoTest {
    private val context = RuntimeEnvironment.getApplication()
    private val store = PhotoStore(context)
    private val today = LocalDate.parse("2026-12-29")

    private fun photo(day: String, name: String, bytes: Int = 1_000): File = store.file("$day/$name.jpg").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(bytes)) }

    @After fun clean() { File(context.filesDir, "images").deleteRecursively() }

    @Test fun `DC-18 the file goes, the others stay, and it is known as deleted rather than out of time`() = runBlocking {
        val gone = photo("2026-12-29", "a")
        val kept = photo("2026-12-29", "b")
        val before = store.deletions.value
        assertTrue(store.deleteKept(gone))
        assertFalse(gone.exists())
        assertTrue(kept.isFile)
        assertTrue(store.wasDeleted(gone))
        assertFalse(store.wasDeleted(kept))
        assertEquals("what is on screen looks again", before + 1, store.deletions.value)
        assertEquals("the note beside it is not a photo", PhotoUsage(1, 1_000), store.usage())
    }

    @Test fun `ST-28 counts and sizes chat photos only, and each choice removes what it says`() = runBlocking {
        photo("2026-12-29", "today"); photo("2026-12-22", "a week"); photo("2026-12-21", "older", 5_000); photo("2026-12-01", "oldest", 7_000)
        val staged = store.draftPhoto("staged.jpg").apply { parentFile!!.mkdirs(); writeText("x") }
        val profile = store.profilePhoto("me.jpg").apply { parentFile!!.mkdirs(); writeText("x") }
        assertEquals(PhotoUsage(4, 14_000), store.usage())
        assertEquals(2, store.olderThan(today, 7))
        assertEquals(2, store.deleteKept(today, 7))
        assertEquals(PhotoUsage(2, 2_000), store.usage())
        assertEquals(2, store.deleteKept(today, null))
        assertEquals(PhotoUsage(0, 0), store.usage())
        assertTrue(staged.isFile && profile.isFile)
    }

    @Test fun `DC-14 the note about a deleted photo goes when its day runs out`() = runBlocking {
        val gone = photo("2026-11-01", "a")
        store.deleteKept(gone)
        store.prune(today, 30)
        assertFalse(store.wasDeleted(gone))
    }
}
