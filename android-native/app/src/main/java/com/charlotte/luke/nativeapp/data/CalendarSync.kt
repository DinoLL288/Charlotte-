package com.charlotte.luke.nativeapp.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Batch F2 — device calendar sync.
 *
 * What the website actually does (calendar.html "Sync our calendar" +
 * functions/api/calendar-sync.js + functions/api/calendar-feed.ics.js):
 * there is NO Google Calendar API sync and NO Apple Calendar API sync.
 * POST /api/calendar-sync {action: "get"|"rotate"} returns a private,
 * tokenised .ics feed URL (https://…/api/calendar-feed.ics?token=… and
 * the webcal: twin). Google Calendar subscribes by pasting that URL
 * ("From URL"); Apple Calendar opens the webcal: link. It is one-way,
 * read-only, and refreshes about every 15 minutes. The feed carries
 * every stored event (timed, or all-day when no start time), the apart
 * quiet-day ranges, and the three yearly specials (birthdays,
 * anniversary, RRULE:FREQ=YEARLY).
 *
 * The Android-native equivalent, in the same one-way site→device
 * direction:
 *  1. A device calendar ("Us · Charlotte & Luke") written through the
 *     Calendar Provider (WRITE_CALENDAR), so the events show up in
 *     whatever calendar app Luke already uses on his phone. Same
 *     coverage as the feed: stored events + quiet days + yearly
 *     specials. Toggling sync off deletes the copied events again.
 *  2. The same private .ics feed link, fetched from /api/calendar-sync,
 *     with Copy — paste it into Google Calendar on the web ("From URL")
 *     for cloud sync, or into Apple Calendar on an iPhone/Mac.
 *     Apple Calendar does not exist on Android, so there is no native
 *     Apple subscribe button to fake; the link is the honest equivalent.
 *
 * Times are Perth local times, exactly like the feed's floating
 * DTSTART values (no UTC conversion): a 3pm shift stays 3pm.
 */

val DEVICE_CALENDAR_NAME = "Us · Charlotte & Luke"
val DEVICE_CALENDAR_ACCOUNT = "Charlotte & Luke"
const val CALENDAR_SYNC_PREFS = "charlotte_calendar_sync"
const val CALENDAR_SYNC_ENABLED_KEY = "enabled"

private val PERTH_ZONE: ZoneId = ZoneId.of("Australia/Perth")
private val TIME_PATTERN = Regex("""^(\d{1,2}):(\d{2})$""")

/** One event as it will be written to the device calendar. */
data class DeviceSyncItem(
    /** Stable key: the site event id, "special:<id>", or "quiet:<id>". */
    val key: String,
    val title: String,
    val description: String,
    val startMillis: Long,
    val endMillis: Long,
    val allDay: Boolean,
    /** e.g. "FREQ=YEARLY" for birthdays/anniversary, null otherwise. */
    val rrule: String? = null,
)

/** Start/end for one site event, mirroring calendar-feed.ics.js. */
data class DeviceEventTimes(val startMillis: Long, val endMillis: Long, val allDay: Boolean)

fun parseSiteTime(value: String): LocalTime? {
    val match = TIME_PATTERN.find(value.trim()) ?: return null
    val hour = match.groupValues[1].toIntOrNull() ?: return null
    val minute = match.groupValues[2].toIntOrNull() ?: return null
    if (hour !in 0..23 || minute !in 0..59) return null
    return LocalTime.of(hour, minute)
}

/**
 * Timed when the event has a valid startTime; otherwise all-day.
 * No endTime → 60 minutes (feed rule). End at or before start rolls
 * to the next day (feed rule: endTotal += 24h).
 */
fun deviceEventTimes(date: LocalDate, startTime: String, endTime: String): DeviceEventTimes {
    val start = parseSiteTime(startTime)
    if (start == null) {
        val dayStart = date.atStartOfDay(PERTH_ZONE).toInstant().toEpochMilli()
        val dayEnd = date.plusDays(1).atStartOfDay(PERTH_ZONE).toInstant().toEpochMilli()
        return DeviceEventTimes(dayStart, dayEnd, allDay = true)
    }
    val startMillis = ZonedDateTime.of(date, start, PERTH_ZONE).toInstant().toEpochMilli()
    val end = parseSiteTime(endTime)
    var endDateTime = if (end != null) ZonedDateTime.of(date, end, PERTH_ZONE) else ZonedDateTime.of(date, start, PERTH_ZONE).plusMinutes(60)
    if (!endDateTime.isAfter(ZonedDateTime.of(date, start, PERTH_ZONE))) {
        endDateTime = endDateTime.plusDays(1)
    }
    return DeviceEventTimes(startMillis, endDateTime.toInstant().toEpochMilli(), allDay = false)
}

/** Title exactly as the feed writes it. */
fun deviceSyncTitle(ev: CalendarEvent): String =
    if (ev.kind == "whatsapp-call") "WhatsApp ${ev.callType ?: ""} call".trim()
    else ev.title.ifBlank { "Our event" }

/** Description exactly as the feed builds it (details · duration · by). */
fun deviceSyncDescription(ev: CalendarEvent): String = listOfNotNull(
    ev.time.takeIf { it.isNotBlank() },
    if (ev.kind == "whatsapp-call" && ev.durationMinutes != null) "Duration: ${ev.durationMinutes} minutes" else null,
    if (ev.kind == "whatsapp-call" && ev.initiatedBy?.isNotBlank() == true) "Started by: ${ev.initiatedBy}" else null,
).joinToString(" · ")

/** The three yearly specials from assets/js/special-dates.js, as feed items. */
fun specialSyncItems(year: Int): List<DeviceSyncItem> = listOf(
    Triple("charlotte-birthday", "🎂 Charlotte’s birthday", "03-09"),
    Triple("luke-birthday", "🎂 Luke’s birthday", "07-21"),
    Triple("anniversary", "💛 Our anniversary", "10-26"),
).map { (id, title, monthDay) ->
    val date = LocalDate.parse("$year-$monthDay")
    val times = deviceEventTimes(date, "", "")
    DeviceSyncItem(
        key = "special:$id",
        title = title,
        description = "",
        startMillis = times.startMillis,
        endMillis = times.endMillis,
        allDay = true,
        rrule = "FREQ=YEARLY",
    )
}

/** Apart quiet-day ranges, as feed items (one all-day range each). */
fun quietDaySyncItems(entries: List<ApartEntry>): List<DeviceSyncItem> = entries.mapNotNull { entry ->
    val from = runCatching { LocalDate.parse(entry.from) }.getOrNull() ?: return@mapNotNull null
    val until = runCatching { LocalDate.parse(entry.until) }.getOrNull() ?: return@mapNotNull null
    if (until < from || entry.id.isBlank()) return@mapNotNull null
    val start = from.atStartOfDay(PERTH_ZONE).toInstant().toEpochMilli()
    val end = until.plusDays(1).atStartOfDay(PERTH_ZONE).toInstant().toEpochMilli()
    DeviceSyncItem(
        key = "quiet:${entry.id}",
        title = "🌙 ${entry.author.ifBlank { "Us" }} · quiet days",
        description = entry.note,
        startMillis = start,
        endMillis = end,
        allDay = true,
    )
}

/**
 * Everything the feed publishes, flattened for the device calendar:
 * stored events (keyed by site id; events without an id are skipped —
 * they cannot be tracked for updates), quiet days, yearly specials.
 */
fun buildSyncItems(
    events: Map<String, List<CalendarEvent>>,
    apartEntries: List<ApartEntry>,
    year: Int,
): List<DeviceSyncItem> {
    val items = mutableListOf<DeviceSyncItem>()
    for ((dateKey, list) in events) {
        val date = runCatching { LocalDate.parse(dateKey) }.getOrNull() ?: continue
        for (ev in list) {
            if (ev.specialDate || ev.quietDay) continue // rendered from specials/apart, not stored
            val id = ev.id ?: continue
            val times = deviceEventTimes(date, ev.startTime, ev.endTime)
            items += DeviceSyncItem(
                key = "event:$id",
                title = deviceSyncTitle(ev),
                description = deviceSyncDescription(ev),
                startMillis = times.startMillis,
                endMillis = times.endMillis,
                allDay = times.allDay,
            )
        }
    }
    items += quietDaySyncItems(apartEntries)
    items += specialSyncItems(year)
    return items
}

data class DeviceSyncResult(val added: Int, val updated: Int, val removed: Int)

/**
 * The on-device side: a dedicated local calendar written through the
 * Calendar Provider, with a site-key → device-row map in prefs so a
 * later sync updates in place instead of duplicating, and deletes
 * events that left the site.
 *
 * A local (ACCOUNT_TYPE_LOCAL) calendar is deliberate: it needs no
 * Google account credential, shows up in the phone's calendar app
 * straight away, and never pushes our shared events into Luke's
 * personal Google account. The .ics feed link (above) is the route
 * for Google/Apple cloud subscription.
 */
class DeviceCalendarSync(private val context: Context) {
    private val prefs = context.getSharedPreferences(CALENDAR_SYNC_PREFS, Context.MODE_PRIVATE)

    var isEnabled: Boolean
        get() = prefs.getBoolean(CALENDAR_SYNC_ENABLED_KEY, false)
        set(value) { prefs.edit().putBoolean(CALENDAR_SYNC_ENABLED_KEY, value).apply() }

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, android.Manifest.permission.WRITE_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_CALENDAR) ==
                PackageManager.PERMISSION_GRANTED

    private fun storedRowId(key: String): Long? {
        val raw = prefs.getString("row:$key", null) ?: return null
        return raw.toLongOrNull()
    }

    private fun storeRowId(key: String, rowId: Long) {
        prefs.edit().putString("row:$key", rowId.toString()).apply()
    }

    private fun forgetRowId(key: String) {
        prefs.edit().remove("row:$key").apply()
    }

    /** Find our calendar, or create it. Null when the provider refuses. */
    fun findOrCreateCalendar(): Long? {
        val resolver = context.contentResolver
        resolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            arrayOf(CalendarContract.Calendars._ID),
            "${CalendarContract.Calendars.ACCOUNT_NAME}=? AND ${CalendarContract.Calendars.ACCOUNT_TYPE}=? AND ${CalendarContract.Calendars.NAME}=?",
            arrayOf(DEVICE_CALENDAR_ACCOUNT, CalendarContract.ACCOUNT_TYPE_LOCAL, DEVICE_CALENDAR_NAME),
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) return cursor.getLong(0)
        }
        val values = ContentValues().apply {
            put(CalendarContract.Calendars.ACCOUNT_NAME, DEVICE_CALENDAR_ACCOUNT)
            put(CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
            put(CalendarContract.Calendars.NAME, DEVICE_CALENDAR_NAME)
            put(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, DEVICE_CALENDAR_NAME)
            put(CalendarContract.Calendars.CALENDAR_COLOR, 0xFF2A78A8.toInt())
            put(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL, CalendarContract.Calendars.CAL_ACCESS_OWNER)
            put(CalendarContract.Calendars.OWNER_ACCOUNT, DEVICE_CALENDAR_ACCOUNT)
            put(CalendarContract.Calendars.VISIBLE, 1)
            put(CalendarContract.Calendars.SYNC_EVENTS, 1)
        }
        return resolver.insert(CalendarContract.Calendars.CONTENT_URI, values)
            ?.let { ContentUris.parseId(it) }
    }

    /**
     * Upsert [items] into our device calendar and delete rows whose
     * site key is gone. Returns counts; throws on provider failure so
     * the caller can report it instead of pretending sync worked.
     */
    fun sync(items: List<DeviceSyncItem>): DeviceSyncResult {
        val calendarId = findOrCreateCalendar()
            ?: throw IllegalStateException("Could not create the device calendar.")
        val resolver = context.contentResolver
        var added = 0
        var updated = 0
        val seen = mutableSetOf<String>()
        for (item in items) {
            seen += item.key
            val values = ContentValues().apply {
                put(CalendarContract.Events.CALENDAR_ID, calendarId)
                put(CalendarContract.Events.TITLE, item.title)
                put(CalendarContract.Events.DESCRIPTION, item.description)
                put(CalendarContract.Events.DTSTART, item.startMillis)
                put(CalendarContract.Events.DTEND, item.endMillis)
                put(CalendarContract.Events.EVENT_TIMEZONE, "Australia/Perth")
                put(CalendarContract.Events.ALL_DAY, if (item.allDay) 1 else 0)
                if (item.rrule != null) put(CalendarContract.Events.RRULE, item.rrule)
            }
            val rowId = storedRowId(item.key)
            if (rowId != null) {
                val rows = resolver.update(
                    ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, rowId),
                    values, null, null,
                )
                if (rows > 0) { updated++; continue }
                forgetRowId(item.key) // row was deleted on-device; re-insert below
            }
            val uri = resolver.insert(CalendarContract.Events.CONTENT_URI, values)
                ?: throw IllegalStateException("Could not write “${item.title}” to the device calendar.")
            storeRowId(item.key, ContentUris.parseId(uri))
            added++
        }
        // Remove rows whose site key no longer exists.
        var removed = 0
        val stale = prefs.all.keys
            .filter { it.startsWith("row:") }
            .map { it.removePrefix("row:") }
            .filter { it !in seen }
        for (key in stale) {
            val rowId = storedRowId(key) ?: continue
            resolver.delete(
                ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, rowId),
                null, null,
            )
            forgetRowId(key)
            removed++
        }
        return DeviceSyncResult(added, updated, removed)
    }

    /** Toggle-off cleanup: delete every copied event and forget the map. */
    fun removeAllSynced() {
        val resolver = context.contentResolver
        for (key in prefs.all.keys.filter { it.startsWith("row:") }.map { it.removePrefix("row:") }) {
            val rowId = storedRowId(key) ?: continue
            runCatching {
                resolver.delete(
                    ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, rowId),
                    null, null,
                )
            }
            forgetRowId(key)
        }
    }
}
