package com.charlotte.luke.nativeapp.data

import android.content.Context
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * Device-local game state, mirroring the website's localStorage keys.
 * Nothing here is shared — the site keeps all of these per device too:
 * - advent-2026-opened: opened Advent doors (assets/js/advent.js)
 * - open-when-opened:<user>: opened letters with ISO dates
 *   (assets/js/open-when-letters.js)
 * - charlotte-secrets-v1: found whispers/stars/riddle (secrets.js)
 * - charlotte-journey-v1: solved Grand Journey stops (journey.js)
 * - would-you-rather-awarded-<date>: match-token award flags
 *   (would-you-rather.js)
 */
class LocalGameStore(context: Context) {
    private val prefs = context.getSharedPreferences("charlotte_games", Context.MODE_PRIVATE)

    fun loadAdventOpened(): List<Int> {
        val raw = prefs.getString(ADVENT_KEY, null) ?: return emptyList()
        return runCatching { siteJson.decodeFromString(ListSerializer(Int.serializer()), raw) }
            .getOrDefault(emptyList())
    }

    fun saveAdventOpened(days: List<Int>) {
        prefs.edit().putString(ADVENT_KEY, siteJson.encodeToString(ListSerializer(Int.serializer()), days)).apply()
    }

    fun loadOpenWhenOpened(user: String): Map<String, String> {
        val raw = prefs.getString(openWhenKey(user), null) ?: return emptyMap()
        return runCatching {
            siteJson.decodeFromString(MapSerializer(String.serializer(), String.serializer()), raw)
        }.getOrDefault(emptyMap())
    }

    fun saveOpenWhenOpened(user: String, opened: Map<String, String>) {
        prefs.edit().putString(openWhenKey(user), siteJson.encodeToString(MapSerializer(String.serializer(), String.serializer()), opened)).apply()
    }

    fun loadSecretsFound(): Set<String> {
        val raw = prefs.getString(SECRETS_KEY, null) ?: return emptySet()
        return runCatching { siteJson.decodeFromString(ListSerializer(String.serializer()), raw).toSet() }
            .getOrDefault(emptySet())
    }

    fun saveSecretsFound(found: Set<String>) {
        prefs.edit().putString(SECRETS_KEY, siteJson.encodeToString(ListSerializer(String.serializer()), found.toList())).apply()
    }

    fun loadJourneySolved(): Set<String> {
        val raw = prefs.getString(JOURNEY_KEY, null) ?: return emptySet()
        return runCatching { siteJson.decodeFromString(ListSerializer(String.serializer()), raw).toSet() }
            .getOrDefault(emptySet())
    }

    fun saveJourneySolved(solved: Set<String>) {
        prefs.edit().putString(JOURNEY_KEY, siteJson.encodeToString(ListSerializer(String.serializer()), solved.toList())).apply()
    }

    fun isWyrAwarded(dateKey: String): Boolean =
        prefs.getBoolean(WYR_AWARD_PREFIX + dateKey, false)

    fun markWyrAwarded(dateKey: String) {
        prefs.edit().putBoolean(WYR_AWARD_PREFIX + dateKey, true).apply()
    }

    companion object {
        const val ADVENT_KEY = "advent-2026-opened"
        const val SECRETS_KEY = "charlotte-secrets-v1"
        const val JOURNEY_KEY = "charlotte-journey-v1"
        const val WYR_AWARD_PREFIX = "would-you-rather-awarded-"
        fun openWhenKey(user: String) = "open-when-opened:$user"
    }
}
