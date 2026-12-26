package com.noop.alarm

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.util.Calendar

/**
 * RS-6-04: Scheduling, boot re-arm, receiver re-arm, and wake-window advance tests for
 * [SmartAlarmScheduler], [SmartAlarmBootReceiver], and [SmartAlarmReceiver].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class SmartAlarmSchedulingTest {

    private lateinit var context: Context
    private lateinit var store: SmartAlarmStore
    private lateinit var am: AlarmManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val prefs = context.getSharedPreferences("noop_smart_alarm", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        store = SmartAlarmStore(prefs)
        am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    }

    @Test
    fun nextFireTimeHonoursRepeatDaysAndTomorrowRollover() {
        // Monday 2026-08-24 08:00 local; Tue/Thu alarm at 06:30 + 30 min window -> Tue 2026-08-25 07:00
        val monMorning = Calendar.getInstance().apply {
            set(2026, Calendar.AUGUST, 24, 8, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val d = SmartAlarmScheduler.nextDeadline(
            now = monMorning,
            weekdays = setOf(Calendar.TUESDAY, Calendar.THURSDAY),
            windowMinutes = 30,
            afterFire = false,
        ) { 6 * 60 + 30 }!!

        assertEquals(Calendar.TUESDAY, d.get(Calendar.DAY_OF_WEEK))
        assertEquals(25, d.get(Calendar.DAY_OF_MONTH))
        assertEquals(7, d.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, d.get(Calendar.MINUTE))

        // Thursday after 07:00 -> rolls to next week's Tuesday (2026-09-01)
        val thuAfternoon = Calendar.getInstance().apply {
            set(2026, Calendar.AUGUST, 27, 14, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val next = SmartAlarmScheduler.nextDeadline(
            now = thuAfternoon,
            weekdays = setOf(Calendar.TUESDAY, Calendar.THURSDAY),
            windowMinutes = 30,
            afterFire = false,
        ) { 6 * 60 + 30 }!!

        assertEquals(Calendar.TUESDAY, next.get(Calendar.DAY_OF_WEEK))
        assertEquals(Calendar.SEPTEMBER, next.get(Calendar.MONTH))
        assertEquals(1, next.get(Calendar.DAY_OF_MONTH))
    }

    @Test
    fun armSchedulesExactAlarmClockAndPersistsWindowEdges() {
        store.enabled = true
        store.targetMinutes = 6 * 60 + 30
        store.windowMinutes = 30

        val scheduled = SmartAlarmScheduler.arm(context, store)
        assertNotNull(scheduled)
        assertEquals(scheduled!!, store.scheduledDeadlineMs)
        assertEquals(scheduled - 30L * 60_000L, store.scheduledWindowStartMs)

        val nextClock = am.nextAlarmClock
        assertNotNull(nextClock)
        assertEquals(scheduled, nextClock!!.triggerTime)
    }

    @Test
    fun rearmAfterRebootKeepsFutureDeadlineAndReschedulesPastDeadline() {
        store.enabled = true
        val now = System.currentTimeMillis()
        val futureDeadline = now + 3_600_000L
        store.scheduledDeadlineMs = futureDeadline

        SmartAlarmScheduler.rearmPersisted(context, store, nowMs = now)
        assertEquals(futureDeadline, am.nextAlarmClock?.triggerTime)

        // Post-deadline reboot (RS-6-04 bug fix): must re-arm the next future occurrence rather than
        // dropping the enabled alarm silently.
        Shadows.shadowOf(am).scheduledAlarms.clear()
        store.scheduledDeadlineMs = now - 60_000L
        SmartAlarmBootReceiver().onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))

        val rearmed = am.nextAlarmClock
        assertNotNull(rearmed)
        assertTrue(rearmed!!.triggerTime > now)
        assertEquals(rearmed.triggerTime, store.scheduledDeadlineMs)
    }

    @Test
    fun rearmAfterRebootNoOpsWhenDisabled() {
        store.enabled = false
        store.scheduledDeadlineMs = System.currentTimeMillis() + 3_600_000L

        SmartAlarmBootReceiver().onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertNull(am.nextAlarmClock)
    }

    @Test
    fun receiverFiresNotificationAndRearmsNextDayWhenEnabled() {
        store.enabled = true
        store.targetMinutes = 6 * 60 + 30
        store.windowMinutes = 30
        val beforeDeadline = System.currentTimeMillis() + 600_000L
        store.scheduledDeadlineMs = beforeDeadline
        store.scheduledWindowStartMs = beforeDeadline - 1_800_000L

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancelAll()

        SmartAlarmReceiver().onReceive(
            context,
            Intent(SmartAlarmScheduler.ACTION_FIRE).putExtra(SmartAlarmScheduler.EXTRA_SMART, true),
        )

        val next = am.nextAlarmClock
        assertNotNull(next)
        assertTrue(next!!.triggerTime > System.currentTimeMillis())
        assertEquals(1, Shadows.shadowOf(nm).allNotifications.size)
        assertEquals(SmartAlarmReceiver.CHANNEL_ID, Shadows.shadowOf(nm).allNotifications.single().channelId)
    }

    @Test
    fun advanceToClampsWithinWakeWindow() {
        store.enabled = true
        val start = System.currentTimeMillis() + 1_000_000L
        val deadline = start + 1_800_000L
        store.scheduledWindowStartMs = start
        store.scheduledDeadlineMs = deadline

        // Too early -> clamped to windowStartMs
        SmartAlarmScheduler.advanceTo(context, store, start - 500_000L)
        assertEquals(start, am.nextAlarmClock?.triggerTime)

        // Inside window -> exact clamped instant
        val mid = start + 600_000L
        SmartAlarmScheduler.advanceTo(context, store, mid)
        assertEquals(mid, am.nextAlarmClock?.triggerTime)
    }
}
