package com.music.bitchord.data.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoBackupTest {

    private fun copies(days: IntRange) = days.map { "andys-music-2027-01-%02d-040000.zip".format(it) }.toSet()

    @Test
    fun `only the oldest of its own copies go`() {
        val own = copies(1..9)
        val others = setOf("andys-music-2026-12-01-040000.zip", "photo.jpg")
        assertEquals(copies(1..2), AutoBackup.outdated(own, own + others))
    }

    @Test
    fun `copies already deleted by hand don't count as kept`() {
        val own = copies(1..9)
        assertTrue(AutoBackup.outdated(own, copies(3..9)).isEmpty())
    }
}
