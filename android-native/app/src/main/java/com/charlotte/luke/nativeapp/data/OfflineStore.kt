package com.charlotte.luke.nativeapp.data

import android.content.Context
import com.charlotte.luke.nativeapp.logic.QueuedOp
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

/**
 * Durable offline storage for bathroom + mood + calendar + notes — the same
 * plain-SharedPreferences + JSON pattern the app already uses for
 * game state (LocalGameStore), so no new dependency for this alone.
 * SharedPreferences writes are atomic per edit and survive app
 * restarts and process death, which is all the outbox needs: a list
 * of queued writes plus the last-known mood entries, bathroom
 * state and calendar events, so those screens still show something
 * with no connection.
 *
 * Every read and write is failure-proof: corrupt JSON, a wrong stored
 * type, or a preferences failure reads as "nothing saved" and a save
 * becomes a no-op. Offline convenience data must never crash startup
 * or a screen load.
 */
class OfflineStore(context: Context) {
    private val prefs = runCatching {
        context.getSharedPreferences("charlotte_offline", Context.MODE_PRIVATE)
    }.getOrNull()

    fun loadQueue(): List<QueuedOp> = runCatching {
        val raw = prefs?.getString(QUEUE_KEY, null) ?: return@runCatching emptyList()
        siteJson.decodeFromString(ListSerializer(QueuedOp.serializer()), raw)
    }.getOrDefault(emptyList())

    fun saveQueue(ops: List<QueuedOp>) {
        runCatching {
            prefs?.edit()?.putString(
                QUEUE_KEY,
                siteJson.encodeToString(ListSerializer(QueuedOp.serializer()), ops),
            )?.apply()
        }
    }

    fun loadCachedMood(): Map<String, Map<String, List<MoodEntry>>>? = runCatching {
        val raw = prefs?.getString(CACHED_MOOD_KEY, null) ?: return@runCatching null
        siteJson.decodeFromString(
            MapSerializer(
                String.serializer(),
                MapSerializer(String.serializer(), ListSerializer(MoodEntry.serializer())),
            ),
            raw,
        )
    }.getOrNull()

    fun saveCachedMood(entries: Map<String, Map<String, List<MoodEntry>>>) {
        runCatching {
            prefs?.edit()?.putString(
                CACHED_MOOD_KEY,
                siteJson.encodeToString(
                    MapSerializer(
                        String.serializer(),
                        MapSerializer(String.serializer(), ListSerializer(MoodEntry.serializer())),
                    ),
                    entries,
                ),
            )?.apply()
        }
    }

    fun loadCachedBathroom(): BathroomResponse? = runCatching {
        val raw = prefs?.getString(CACHED_BATHROOM_KEY, null) ?: return@runCatching null
        siteJson.decodeFromString(BathroomResponse.serializer(), raw)
    }.getOrNull()

    fun saveCachedBathroom(data: BathroomResponse) {
        runCatching {
            prefs?.edit()?.putString(
                CACHED_BATHROOM_KEY,
                siteJson.encodeToString(BathroomResponse.serializer(), data),
            )?.apply()
        }
    }

    /**
     * Last-known calendar events (Map<date, events>), saved on every
     * successful calendar fetch. A corrupt or missing entry reads as
     * null, never as an exception, so the cache can never break a load.
     */
    fun loadCachedCalendar(): Map<String, List<CalendarEvent>>? = runCatching {
        val raw = prefs?.getString(CACHED_CALENDAR_KEY, null) ?: return@runCatching null
        siteJson.decodeFromString(
            MapSerializer(String.serializer(), ListSerializer(CalendarEvent.serializer())),
            raw,
        )
    }.getOrNull()

    fun saveCachedCalendar(events: Map<String, List<CalendarEvent>>) {
        runCatching {
            prefs?.edit()?.putString(
                CACHED_CALENDAR_KEY,
                siteJson.encodeToString(
                    MapSerializer(String.serializer(), ListSerializer(CalendarEvent.serializer())),
                    events,
                ),
            )?.apply()
        }
    }

    /**
     * Last-known notes, saved on every successful notes fetch — the
     * same pattern as the calendar cache, so a note whose write
     * landed but whose refetch failed can still report success with
     * the last-known list instead of failing and inviting a retry
     * that would save a duplicate.
     */
    fun loadCachedNotes(): List<Note>? = runCatching {
        val raw = prefs?.getString(CACHED_NOTES_KEY, null) ?: return@runCatching null
        siteJson.decodeFromString(ListSerializer(Note.serializer()), raw)
    }.getOrNull()

    fun saveCachedNotes(notes: List<Note>) {
        runCatching {
            prefs?.edit()?.putString(
                CACHED_NOTES_KEY,
                siteJson.encodeToString(ListSerializer(Note.serializer()), notes),
            )?.apply()
        }
    }

    companion object {
        const val QUEUE_KEY = "offline_queue_v1"
        const val CACHED_MOOD_KEY = "cached_mood_v1"
        const val CACHED_BATHROOM_KEY = "cached_bathroom_v1"
        const val CACHED_CALENDAR_KEY = "cached_calendar_v1"
        const val CACHED_NOTES_KEY = "cached_notes_v1"
    }
}
