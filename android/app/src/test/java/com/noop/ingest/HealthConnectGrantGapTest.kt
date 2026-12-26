package com.noop.ingest

import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.StepsRecord
import com.noop.ingest.HealthConnectImporter.ImportCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** RS-5g / FBF-13: a partial grant still imports, a declined type is asked for again, and the log names what is missing. */
class HealthConnectGrantGapTest {

    private val selected = setOf(ImportCategory.RECOVERY, ImportCategory.ACTIVITY)
    private val stepsAndWorkouts = setOf(
        HealthPermission.getReadPermission(StepsRecord::class),
        HealthPermission.getReadPermission(ExerciseSessionRecord::class),
    )

    @Test fun aDeclinedTypeIsAskedForAgain() {
        val ask = HealthConnectImporter.permissionsToRequest(selected, stepsAndWorkouts, historyAsked = true)
        assertTrue(HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class) in ask)
        assertTrue(ask.none { it in stepsAndWorkouts })
        assertFalse(HealthConnectImporter.HISTORY_PERMISSION in ask)
    }

    @Test fun everythingGrantedAsksForNothing() {
        val all = HealthConnectImporter.permissionsFor(selected) + HealthConnectImporter.HISTORY_PERMISSION
        assertTrue(HealthConnectImporter.permissionsToRequest(selected, all, historyAsked = false).isEmpty())
    }

    @Test fun historyIsAskedForOnlyUntilItHasBeenAsked() {
        val all = HealthConnectImporter.permissionsFor(selected)
        assertEquals(setOf(HealthConnectImporter.HISTORY_PERMISSION), HealthConnectImporter.permissionsToRequest(selected, all, historyAsked = false))
        assertTrue(HealthConnectImporter.permissionsToRequest(selected, all, historyAsked = true).isEmpty())
    }

    @Test fun theLogNamesOnlyCategoriesWithNoGrantAtAll() {
        assertEquals(listOf(ImportCategory.RECOVERY), HealthConnectImporter.categoriesWithoutGrant(selected, stepsAndWorkouts))
        assertEquals(selected.toList(), HealthConnectImporter.categoriesWithoutGrant(selected, emptySet()))
    }
}
