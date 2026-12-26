package com.noop.ingest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * RS-5e / FBF-01: Health Connect silently rejects a whole permission request that names a permission the manifest does
 * not declare. Every permission the importer or the writer can request must therefore be declared.
 */
class HealthConnectManifestTest {

    private val declared: Set<String> by lazy {
        val manifest = listOf("src/main/AndroidManifest.xml", "app/src/main/AndroidManifest.xml").map(::File).first { it.exists() }
        Regex("""<uses-permission\s+android:name="([^"]+)"""").findAll(manifest.readText()).map { it.groupValues[1] }.toSet()
    }

    private fun assertDeclared(what: String, permissions: Set<String>) {
        val missing = permissions - declared
        assertTrue("$what requests undeclared Health Connect permissions: $missing", missing.isEmpty())
    }

    @Test fun everyImportPermissionIsDeclared() {
        assertDeclared("HealthConnectImporter", HealthConnectImporter.permissionsFor(HealthConnectImporter.ALL_CATEGORIES))
        assertDeclared("HealthConnectImporter history", setOf(HealthConnectImporter.HISTORY_PERMISSION))
    }

    @Test fun everyWritebackPermissionIsDeclared() {
        assertDeclared("HealthConnectWriter", HealthConnectWriter.PERMISSIONS)
        assertDeclared("HealthConnectWriter VO2 max", HealthConnectWriter.VO2MAX_PERMISSIONS)
        assertDeclared("HealthConnectWriter exercise", HealthConnectWriter.EXERCISE_PERMISSIONS)
    }

    @Test fun theTwoPermissionsFbf01AddedAreDeclared() {
        assertTrue("android.permission.health.READ_DISTANCE" in declared)
        assertTrue("android.permission.health.WRITE_VO2_MAX" in declared)
    }

    /**
     * Android's own names, as literals on purpose: comparing the library with the manifest cannot catch both being
     * wrong. connect-client before 1.1.0 used a _SESSION suffix, so the phone never offered Mindfulness at all.
     */
    @Test fun mindfulnessUsesThePlatformPermissionNames() {
        val read = "android.permission.health.READ_MINDFULNESS"
        val write = "android.permission.health.WRITE_MINDFULNESS"
        assertEquals(setOf(read), HealthConnectImporter.permissionsFor(setOf(HealthConnectImporter.ImportCategory.MINDFULNESS)))
        assertEquals(setOf(read, write), MindfulnessHealthConnectBridge.PERMISSIONS)
        assertDeclared("Mindfulness", setOf(read, write))
    }
}
