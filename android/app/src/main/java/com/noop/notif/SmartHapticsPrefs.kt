package com.noop.notif

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * A user-chosen person for Smart Haptics (`RS-12e`).
 *
 * Privacy contract: stores ONLY the display name the user typed, whether they are enabled,
 * and their tap count (`1..5`). Message text and notification history are never stored or logged.
 */
data class SmartHapticsPerson(
    val id: String,
    val name: String,
    val enabled: Boolean = true,
    val taps: Int = 2,
)

/**
 * Curated Smart Haptics app entry (`RS-12e`), matching the Notifications board and [com.noop.ui.NotifApp].
 */
data class SmartHapticsAppSpec(
    val packageName: String,
    val name: String,
    val subtitle: String,
    val defaultTaps: Int = 1,
    val isMessaging: Boolean = false,
)

/**
 * SharedPreferences store and pure JSON codec for Smart Haptics (`RS-12e`).
 *
 * Stores ONLY user configuration (master switch, calls/messages toggles and tap counts,
 * user-chosen people list, per-app toggles/taps, and important-only flag). Never stores or
 * logs message text, sender history, or notification payloads.
 */
object SmartHapticsPrefs {
    private const val FILE = "noop_notif_prefs"

    const val KEY_MASTER = "notif.smartHaptics.master"
    const val KEY_CALLS_ENABLED = "notif.smartHaptics.calls.enabled"
    const val KEY_CALLS_TAPS = "notif.smartHaptics.calls.taps"
    const val KEY_MESSAGES_ENABLED = "notif.smartHaptics.messages.enabled"
    const val KEY_MESSAGES_TAPS = "notif.smartHaptics.messages.taps"
    const val KEY_PEOPLE = "notif.smartHaptics.people"
    const val KEY_IMPORTANT_ONLY = "notif.smartHaptics.importantOnly"

    const val MIN_TAPS = 1
    const val MAX_TAPS = 5
    const val DEFAULT_CALLS_TAPS = 3
    const val DEFAULT_MESSAGES_TAPS = 1

    /** Curated app catalog shown in Smart Haptics (`RS-12e`). */
    val APP_CATALOG: List<SmartHapticsAppSpec> = listOf(
        SmartHapticsAppSpec("com.google.android.apps.messaging", "Messages", "SMS and RCS", defaultTaps = 1, isMessaging = true),
        SmartHapticsAppSpec("com.whatsapp", "WhatsApp", "Messages and calls", defaultTaps = 2, isMessaging = true),
        SmartHapticsAppSpec("org.thoughtcrime.securesms", "Signal", "Messages and calls", defaultTaps = 2, isMessaging = true),
        SmartHapticsAppSpec("org.telegram.messenger", "Telegram", "Messages and calls", defaultTaps = 2, isMessaging = true),
        SmartHapticsAppSpec("com.google.android.gm", "Gmail", "Mail", defaultTaps = 1),
        SmartHapticsAppSpec("com.microsoft.office.outlook", "Outlook", "Mail", defaultTaps = 1),
        SmartHapticsAppSpec("com.Slack", "Slack", "Work chat", defaultTaps = 1, isMessaging = true),
        SmartHapticsAppSpec("com.microsoft.teams", "Teams", "Work chat", defaultTaps = 1, isMessaging = true),
        SmartHapticsAppSpec("com.google.android.calendar", "Calendar", "Event reminders", defaultTaps = 2),
    )

    val MESSAGING_PACKAGES: Set<String> = APP_CATALOG
        .filter { it.isMessaging }
        .mapTo(LinkedHashSet()) { it.packageName }

    private fun prefs(ctx: Context) =
        ctx.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun contains(ctx: Context, key: String): Boolean = prefs(ctx).contains(key)

    fun clampTaps(taps: Int): Int = taps.coerceIn(MIN_TAPS, MAX_TAPS)

    fun masterEnabled(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_MASTER, false)

    fun setMasterEnabled(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_MASTER, on).apply()
    }

    fun callsEnabled(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_CALLS_ENABLED, false)

    fun setCallsEnabled(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_CALLS_ENABLED, on).apply()
    }

    fun callsTaps(ctx: Context): Int = clampTaps(prefs(ctx).getInt(KEY_CALLS_TAPS, DEFAULT_CALLS_TAPS))

    fun setCallsTaps(ctx: Context, taps: Int) {
        prefs(ctx).edit().putInt(KEY_CALLS_TAPS, clampTaps(taps)).apply()
    }

    fun messagesEnabled(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_MESSAGES_ENABLED, true)

    fun setMessagesEnabled(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_MESSAGES_ENABLED, on).apply()
    }

    fun messagesTaps(ctx: Context): Int = clampTaps(prefs(ctx).getInt(KEY_MESSAGES_TAPS, DEFAULT_MESSAGES_TAPS))

    fun setMessagesTaps(ctx: Context, taps: Int) {
        prefs(ctx).edit().putInt(KEY_MESSAGES_TAPS, clampTaps(taps)).apply()
    }

    fun importantOnly(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_IMPORTANT_ONLY, false)

    fun setImportantOnly(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_IMPORTANT_ONLY, on).apply()
    }

    fun appEnabled(ctx: Context, packageName: String): Boolean =
        prefs(ctx).getBoolean("app.$packageName.enabled", false)

    fun setAppEnabled(ctx: Context, packageName: String, on: Boolean) {
        prefs(ctx).edit().putBoolean("app.$packageName.enabled", on).apply()
    }

    fun appTaps(ctx: Context, packageName: String, defaultTaps: Int = 2): Int {
        val p = prefs(ctx)
        val key = "notif.smartHaptics.app.$packageName.taps"
        if (p.contains(key)) return clampTaps(p.getInt(key, defaultTaps))
        return clampTaps(defaultTaps)
    }

    fun setAppTaps(ctx: Context, packageName: String, taps: Int) {
        prefs(ctx).edit().putInt("notif.smartHaptics.app.$packageName.taps", clampTaps(taps)).apply()
    }

    fun people(ctx: Context): List<SmartHapticsPerson> =
        decodePeople(prefs(ctx).getString(KEY_PEOPLE, null))

    fun setPeople(ctx: Context, list: List<SmartHapticsPerson>) {
        prefs(ctx).edit().putString(KEY_PEOPLE, encodePeople(list)).apply()
    }

    /** Raw JSON string of chosen people for backup export, or null if empty. */
    fun rawPeopleJson(ctx: Context): String? {
        val list = people(ctx)
        return if (list.isEmpty()) null else encodePeople(list)
    }

    /** Apply a restored people JSON payload (validated through [decodePeople]). */
    fun applyPeopleJson(ctx: Context, json: String) {
        setPeople(ctx, decodePeople(json))
    }

    /** Pure JSON encoder for the chosen people list — emits ONLY id, name, enabled, taps. */
    fun encodePeople(list: List<SmartHapticsPerson>): String {
        val arr = JSONArray()
        for (p in list) {
            val trimmed = p.name.trim()
            if (trimmed.isEmpty()) continue
            arr.put(
                JSONObject()
                    .put("id", p.id.ifBlank { trimmed.lowercase() })
                    .put("name", trimmed)
                    .put("enabled", p.enabled)
                    .put("taps", clampTaps(p.taps)),
            )
        }
        return arr.toString()
    }

    /** Pure JSON decoder for the chosen people list; malformed input degrades to empty. */
    fun decodePeople(json: String?): List<SmartHapticsPerson> {
        if (json.isNullOrBlank()) return emptyList()
        val arr = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        val seen = LinkedHashSet<String>()
        val out = ArrayList<SmartHapticsPerson>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val name = obj.optString("name", "").trim()
            if (name.isEmpty()) continue
            val norm = name.lowercase()
            if (!seen.add(norm)) continue
            val id = obj.optString("id", norm).ifBlank { norm }
            val enabled = obj.optBoolean("enabled", true)
            val taps = clampTaps(obj.optInt("taps", 2))
            out.add(SmartHapticsPerson(id = id, name = name, enabled = enabled, taps = taps))
        }
        return out
    }

    /** Add a person by name (deduplicated case-insensitively). Returns the updated list. */
    fun addPerson(existing: List<SmartHapticsPerson>, name: String, taps: Int = 2): List<SmartHapticsPerson> {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return existing
        if (existing.any { it.name.equals(trimmed, ignoreCase = true) }) return existing
        val id = "p_${trimmed.lowercase().replace(Regex("[^a-z0-9]+"), "_")}"
        return existing + SmartHapticsPerson(id = id, name = trimmed, enabled = true, taps = clampTaps(taps))
    }

    /** Remove a person by id. Returns the updated list. */
    fun removePerson(existing: List<SmartHapticsPerson>, id: String): List<SmartHapticsPerson> =
        existing.filterNot { it.id == id }
}
