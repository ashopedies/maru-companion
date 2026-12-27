package com.example.advisor

import android.content.Context
import android.content.SharedPreferences
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class AskMaruStoredPreferences(
    val isEnabled: Boolean = false,
    val selectedModelId: String = AdvisorModelConfig.DEFAULT_MODEL_ID,
    val dailyLimit: Int = AskMaruDailyLimitOption.DEFAULT_LIMIT,
    val dailyRequestCount: Int = 0,
    val dailyDateUtc: String = "",
    val includeMemoryContext: Boolean = false
)

/**
 * Dedicated device-local store for non-secret Ask Maru settings.
 * Intentionally separated from [com.example.data.PersonalLocalState], cloud backup,
 * and [com.example.data.PhoneTransferCodec], and excluded in Android backup XML rules.
 */
interface AskMaruSettingsStore {
    fun load(nowMs: Long = System.currentTimeMillis()): AskMaruStoredPreferences
    fun setEnabled(enabled: Boolean)
    fun setSelectedModelId(modelId: String)
    fun setDailyLimit(limit: Int)
    fun setIncludeMemoryContext(include: Boolean)
    fun incrementDailyRequestCount(nowMs: Long = System.currentTimeMillis()): Pair<String, Int>
}

class SharedPreferencesAskMaruSettingsStore(
    context: Context,
    prefsName: String = DEFAULT_PREFS_NAME
) : AskMaruSettingsStore {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    override fun load(nowMs: Long): AskMaruStoredPreferences {
        val todayUtc = formatUtcDate(nowMs)
        val storedDate = prefs.getString(KEY_DAILY_DATE_UTC, "").orEmpty()
        val storedCount = if (storedDate == todayUtc) {
            prefs.getInt(KEY_DAILY_COUNT, 0).coerceAtLeast(0)
        } else {
            0
        }
        val rawModelId = prefs.getString(KEY_MODEL_ID, AdvisorModelConfig.DEFAULT_MODEL_ID)
        val resolvedModelId = AdvisorModelConfig.resolve(rawModelId).id
        val rawLimit = prefs.getInt(KEY_DAILY_LIMIT, AskMaruDailyLimitOption.DEFAULT_LIMIT)
        val resolvedLimit = AskMaruDailyLimitOption.fromRaw(rawLimit).limit

        return AskMaruStoredPreferences(
            isEnabled = prefs.getBoolean(KEY_ENABLED, false),
            selectedModelId = resolvedModelId,
            dailyLimit = resolvedLimit,
            dailyRequestCount = storedCount,
            dailyDateUtc = todayUtc,
            includeMemoryContext = prefs.getBoolean(KEY_INCLUDE_MEMORY, false)
        )
    }

    override fun setEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    override fun setSelectedModelId(modelId: String) {
        val safeId = AdvisorModelConfig.resolve(modelId).id
        // Intentionally never touches daily count or date.
        prefs.edit().putString(KEY_MODEL_ID, safeId).apply()
    }

    override fun setDailyLimit(limit: Int) {
        val safeLimit = AskMaruDailyLimitOption.fromRaw(limit).limit
        prefs.edit().putInt(KEY_DAILY_LIMIT, safeLimit).apply()
    }

    override fun setIncludeMemoryContext(include: Boolean) {
        prefs.edit().putBoolean(KEY_INCLUDE_MEMORY, include).apply()
    }

    override fun incrementDailyRequestCount(nowMs: Long): Pair<String, Int> {
        val todayUtc = formatUtcDate(nowMs)
        val storedDate = prefs.getString(KEY_DAILY_DATE_UTC, "").orEmpty()
        val nextCount = if (storedDate == todayUtc) {
            prefs.getInt(KEY_DAILY_COUNT, 0).coerceAtLeast(0) + 1
        } else {
            1
        }
        prefs.edit()
            .putString(KEY_DAILY_DATE_UTC, todayUtc)
            .putInt(KEY_DAILY_COUNT, nextCount)
            .apply()
        return todayUtc to nextCount
    }

    companion object {
        const val DEFAULT_PREFS_NAME = "maru_ask_maru_local_prefs"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_MODEL_ID = "selected_model_id"
        private const val KEY_DAILY_LIMIT = "daily_limit"
        private const val KEY_DAILY_COUNT = "daily_count"
        private const val KEY_DAILY_DATE_UTC = "daily_date_utc"
        private const val KEY_INCLUDE_MEMORY = "include_memory_context"

        fun formatUtcDate(epochMs: Long): String {
            val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            return fmt.format(Date(epochMs))
        }
    }
}

class InMemoryAskMaruSettingsStore(
    initial: AskMaruStoredPreferences = AskMaruStoredPreferences()
) : AskMaruSettingsStore {
    private var state: AskMaruStoredPreferences = initial

    override fun load(nowMs: Long): AskMaruStoredPreferences {
        val todayUtc = SharedPreferencesAskMaruSettingsStore.formatUtcDate(nowMs)
        val count = if (state.dailyDateUtc == todayUtc) state.dailyRequestCount else 0
        return state.copy(
            dailyDateUtc = todayUtc,
            dailyRequestCount = count,
            selectedModelId = AdvisorModelConfig.resolve(state.selectedModelId).id,
            dailyLimit = AskMaruDailyLimitOption.fromRaw(state.dailyLimit).limit
        )
    }

    override fun setEnabled(enabled: Boolean) {
        state = state.copy(isEnabled = enabled)
    }

    override fun setSelectedModelId(modelId: String) {
        state = state.copy(selectedModelId = AdvisorModelConfig.resolve(modelId).id)
    }

    override fun setDailyLimit(limit: Int) {
        state = state.copy(dailyLimit = AskMaruDailyLimitOption.fromRaw(limit).limit)
    }

    override fun setIncludeMemoryContext(include: Boolean) {
        state = state.copy(includeMemoryContext = include)
    }

    override fun incrementDailyRequestCount(nowMs: Long): Pair<String, Int> {
        val todayUtc = SharedPreferencesAskMaruSettingsStore.formatUtcDate(nowMs)
        val nextCount = if (state.dailyDateUtc == todayUtc) state.dailyRequestCount + 1 else 1
        state = state.copy(dailyDateUtc = todayUtc, dailyRequestCount = nextCount)
        return todayUtc to nextCount
    }
}
