package com.noop.data

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * RS-5e / FBF-06: when a merged backup leaves two rows `active`, the active-device read picks one deterministically: a
 * real device over the `my-whoop` alias, one with a Bluetooth address over one without, then the most recently seen.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ActiveDeviceOrderTest {

    private val db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, WhoopDatabase::class.java)
        .allowMainThreadQueries().build()
    private val dao = db.whoopDao()

    @After fun close() = db.close()

    private fun row(id: String, peripheralId: String?, lastSeenAt: Long, addedAt: Long = 0L, status: String = "active") =
        PairedDeviceRow(
            id = id, brand = "WHOOP", model = "WHOOP 4.0", nickname = null, peripheralId = peripheralId,
            sourceKind = "liveBLE", capabilities = "hr", status = status, addedAt = addedAt, lastSeenAt = lastSeenAt,
        )

    private fun active(vararg rows: PairedDeviceRow): String? = runBlocking {
        dao.pairedDevices().forEach { dao.upsertPairedDevice(it.copy(status = "paired")) } // clear any seeded row
        rows.forEach { dao.upsertPairedDevice(it) }
        dao.activeDeviceId()
    }

    @Test fun aRealStrapBeatsTheMyWhoopAliasWhateverTheInsertOrder() {
        val alias = row("my-whoop", null, lastSeenAt = 9_000)
        val strap = row("whoop-abc", "AA:BB:CC:DD:EE:01", lastSeenAt = 1_000)
        assertEquals("whoop-abc", active(alias, strap))
        assertEquals("whoop-abc", active(strap, alias))
    }

    @Test fun aRowWithABluetoothAddressBeatsOneWithout() {
        assertEquals("whoop-b", active(row("whoop-a", null, lastSeenAt = 9_000), row("whoop-b", "AA:BB:CC:DD:EE:02", lastSeenAt = 1)))
        assertEquals("whoop-b", active(row("whoop-a", "", lastSeenAt = 9_000), row("whoop-b", "AA:BB:CC:DD:EE:02", lastSeenAt = 1)))
    }

    @Test fun thenTheMostRecentlySeenThenTheNewestThenTheId() {
        assertEquals("whoop-b", active(row("whoop-a", "A", lastSeenAt = 100), row("whoop-b", "B", lastSeenAt = 200)))
        assertEquals("whoop-a", active(row("whoop-a", "A", lastSeenAt = 100, addedAt = 50), row("whoop-b", "B", lastSeenAt = 100, addedAt = 10)))
        assertEquals("whoop-a", active(row("whoop-b", "B", lastSeenAt = 100), row("whoop-a", "A", lastSeenAt = 100)))
    }

    @Test fun oneActiveRowIsStillThatRowAndNoneIsNull() {
        assertEquals("my-whoop", active(row("my-whoop", null, lastSeenAt = 0), row("whoop-x", "X", lastSeenAt = 5, status = "paired")))
        assertEquals(null, active(row("whoop-x", "X", lastSeenAt = 5, status = "paired")))
    }
}
