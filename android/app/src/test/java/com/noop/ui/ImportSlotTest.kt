package com.noop.ui

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** RS-5g / FBF-05: one import at a time, and the slot is always given back. */
class ImportSlotTest {

    @Test fun aSecondClaimIsRefusedUntilTheFirstIsReleased() {
        val slot = ImportSlot()
        assertTrue(slot.claim("Health Connect"))
        assertEquals("Health Connect", slot.running.value)
        assertFalse(slot.claim("WHOOP export"))
        assertEquals("Health Connect", slot.running.value)
        slot.release()
        assertNull(slot.running.value)
        assertTrue(slot.claim("WHOOP export"))
    }

    @Test fun theSlotIsReleasedWhenTheImportThrows() = runBlocking {
        val slot = ImportSlot()
        val thrown = runCatching { slot.runClaimed("Health Connect") { error("read failed") } }.exceptionOrNull()
        assertEquals("read failed", thrown?.message)
        assertNull(slot.running.value)
        assertEquals(3, slot.runClaimed("again") { 3 })
    }

    @Test fun aClaimedSlotRunsNothing() = runBlocking {
        val slot = ImportSlot()
        slot.claim("first")
        var ran = false
        assertNull(slot.runClaimed("second") { ran = true })
        assertFalse(ran)
        assertEquals("first", slot.running.value)
    }

    @Test fun bothImportScreensUseTheSharedRunner() {
        for (file in listOf("DataSourcesScreen.kt", "OnboardingScreen.kt")) {
            val src = java.io.File("src/main/java/com/noop/ui/$file").readText()
            val runImport = src.substringAfter("fun runImport(").substringBefore("\n    }\n")
            assertTrue("$file starts imports through DataImportRunner", "DataImportRunner.start(" in runImport)
            assertFalse("$file must not run an import on the screen's scope", "scope.launch" in runImport)
        }
    }
}
