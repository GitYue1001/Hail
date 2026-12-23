package com.aistra.hail.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupDataTest {
    @Test
    fun encodeDecodeRoundTrip() {
        val data = BackupData(
            exportedAt = "2026-12-22T22:00:00",
            workingMode = HailData.MODE_SHIZUKU_DISABLE,
            tags = listOf(BackupTag("默认", 0), BackupTag("工作", 42)),
            apps = listOf(
                BackupApp("com.a", HailData.DISABLE, true, false, listOf(0, 42)),
                BackupApp("com.b", HailData.STOP, false, true, listOf(0))
            )
        )
        assertEquals(data, BackupData.Codec.decode(BackupData.Codec.encode(data)))
    }

    @Test(expected = IllegalArgumentException::class)
    fun decodeRejectsUnsupportedVersion() {
        BackupData.Codec.decode("{\"version\":99,\"apps\":[]}")
    }

    @Test
    fun groupOrdersByModeAndSkipsEmptyGroups() {
        val apps = listOf(
            BackupApp("com.all", HailData.MODE_SCOPE_ALL),
            BackupApp("com.disable", HailData.DISABLE),
            BackupApp("com.stop", HailData.STOP)
        )
        val groups = BackupData.Logic.group(apps)
        assertEquals(listOf(HailData.STOP, HailData.DISABLE, HailData.MODE_SCOPE_ALL), groups.map { it.first })
        assertEquals(listOf("com.stop"), groups[0].second.map { it.packageName })
    }

    @Test
    fun missingCountCountsUninstalledApps() {
        val apps = listOf(
            BackupApp("com.installed", HailData.STOP),
            BackupApp("com.gone", HailData.DISABLE)
        )
        assertEquals(1, BackupData.Logic.missingCount(apps, setOf("com.installed")))
    }

    @Test
    fun classifySeparatesNewAppsAndModeConflicts() {
        val current = listOf(
            BackupApp("com.same", HailData.STOP),
            BackupApp("com.conflict", HailData.STOP)
        )
        val incoming = listOf(
            BackupApp("com.same", HailData.STOP),
            BackupApp("com.conflict", HailData.DISABLE),
            BackupApp("com.new", HailData.HIDE)
        )
        val (newApps, conflicts) = BackupData.Logic.classify(current, incoming)
        assertEquals(listOf("com.new"), newApps.map { it.packageName })
        assertEquals(1, conflicts.size)
        assertEquals(
            BackupData.RestoreConflict("com.conflict", HailData.STOP, HailData.DISABLE),
            conflicts.first()
        )
    }

    @Test
    fun resolveAppliesSelectedNewAndChosenConflictsOnly() {
        val current = listOf(
            BackupApp("com.conflict", HailData.STOP),
            BackupApp("com.keep", HailData.HIDE)
        )
        val incoming = listOf(
            BackupApp("com.conflict", HailData.DISABLE),
            BackupApp("com.new", HailData.STOP),
            BackupApp("com.skip", HailData.SUSPEND)
        )
        val resolved = BackupData.Logic.resolve(
            current, incoming, setOf("com.new"), setOf("com.conflict")
        )
        assertEquals(3, resolved.size)
        assertEquals(HailData.DISABLE, resolved.first { it.packageName == "com.conflict" }.modeScope)
        assertEquals(HailData.HIDE, resolved.first { it.packageName == "com.keep" }.modeScope)
        assertTrue(resolved.any { it.packageName == "com.new" && it.modeScope == HailData.STOP })
        assertTrue(resolved.none { it.packageName == "com.skip" })
    }

    @Test
    fun resolveKeepsLocalModeWhenConflictNotAdopted() {
        val current = listOf(BackupApp("com.conflict", HailData.STOP))
        val incoming = listOf(BackupApp("com.conflict", HailData.DISABLE))
        val resolved = BackupData.Logic.resolve(current, incoming, emptySet(), emptySet())
        assertEquals(HailData.STOP, resolved.first().modeScope)
    }
}
