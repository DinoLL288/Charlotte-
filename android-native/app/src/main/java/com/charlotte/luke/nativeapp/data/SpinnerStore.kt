package com.charlotte.luke.nativeapp.data

import android.content.Context
import com.charlotte.luke.nativeapp.logic.DateIdea
import kotlinx.serialization.builtins.ListSerializer

/**
 * Device-local date-spinner storage, mirroring the website's localStorage
 * keys ('date-spinner-custom' for added ideas, 'date-spinner-plan' for the
 * locked-in plan). Nothing here is shared — the site keeps these per
 * device too.
 */
class SpinnerStore(context: Context) {
    private val prefs = context.getSharedPreferences("charlotte_spinner", Context.MODE_PRIVATE)

    fun loadCustomIdeas(): List<DateIdea> {
        val raw = prefs.getString(CUSTOM_KEY, null) ?: return emptyList()
        return runCatching {
            siteJson.decodeFromString(ListSerializer(DateIdea.serializer()), raw)
                .filter { it.label.isNotBlank() && it.emoji.isNotBlank() }
                .map { it.copy(label = it.label.trim().take(40), category = it.category.ifBlank { "home" }) }
        }.getOrDefault(emptyList())
    }

    fun saveCustomIdeas(ideas: List<DateIdea>) {
        prefs.edit()
            .putString(CUSTOM_KEY, siteJson.encodeToString(ListSerializer(DateIdea.serializer()), ideas))
            .apply()
    }

    fun loadPlan(): String? = prefs.getString(PLAN_KEY, null)

    fun savePlan(plan: String) {
        prefs.edit().putString(PLAN_KEY, plan).apply()
    }

    fun clearPlan() {
        prefs.edit().remove(PLAN_KEY).apply()
    }

    companion object {
        const val CUSTOM_KEY = "date-spinner-custom"
        const val PLAN_KEY = "date-spinner-plan"
    }
}
