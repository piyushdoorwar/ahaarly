package com.piyushdoorwar.ahaarly.data

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Test

class TempFilesTest {
    @Test fun `QR-14 left-behind imports and exports go, everything else and work in hand stays`() {
        val cache = Files.createTempDirectory("cache").toFile()
        val start = 2_000_000_000_000L
        fun old(name: String, folder: Boolean = false) = File(cache, name).apply {
            if (folder) { mkdirs(); File(this, "photo.jpg").writeText("x") } else writeText("x")
            setLastModified(start - 60_000)
        }
        old("import-1", folder = true); old("sync-restore-2", folder = true); old("drive-export-3.json"); old("drive-import-4.json")
        old("telemetry", folder = true); old("image-cache", folder = true)
        File(cache, "drive-export-now.json").apply { writeText("x"); setLastModified(start + 5_000) }
        TempFiles.clean(cache, start)
        assertEquals(listOf("drive-export-now.json", "image-cache", "telemetry"), cache.list()!!.sorted())
        cache.deleteRecursively()
    }
}
