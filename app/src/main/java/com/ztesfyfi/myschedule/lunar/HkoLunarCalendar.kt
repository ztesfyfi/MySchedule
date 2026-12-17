package com.ztesfyfi.myschedule.lunar

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.json.JSONObject

private val Context.lunarDataStore by preferencesDataStore(name = "lunar_cache_v1")
private val lunarCacheKey = stringPreferencesKey("hko_lunar_api_cache")
private val lunarSyncKey = stringPreferencesKey("hko_lunar_month_sync")

data class LunarSyncResult(val synchronized: Boolean, val dates: Map<String, String>, val error: String? = null)

/** New cache writes use kotlinx.serialization; old JSONObject strings remain readable. */
internal object LunarCacheCodec {
    private val json = Json { ignoreUnknownKeys = true }

    fun encodeDates(values: Map<String, String>): String = json.encodeToString(values)
    fun encodeSyncDays(values: Map<String, Long>): String = json.encodeToString(values)

    fun decodeDates(payload: String): Map<String, String> =
        runCatching { json.decodeFromString<Map<String, String>>(payload) }
            .getOrElse {
                val obj = JSONObject(payload)
                obj.keys().asSequence().associateWith { obj.getString(it) }
            }

    fun decodeSyncDays(payload: String): Map<String, Long> =
        runCatching { json.decodeFromString<Map<String, Long>>(payload) }
            .getOrElse {
                val obj = JSONObject(payload)
                obj.keys().asSequence().associateWith { obj.getLong(it) }
            }
}

object LunarSyncPolicy {
    const val SYNC_INTERVAL_DAYS = 30L
    private val labelPattern = Regex("[\\u4e00-\\u9fff]{1,3}")

    fun supportedMonths(now: LocalDate = LocalDate.now()): ClosedRange<YearMonth> =
        YearMonth.of(now.year, 1)..YearMonth.of(now.year + 2, 12)

    fun isSupported(month: YearMonth, now: LocalDate = LocalDate.now()): Boolean = month in supportedMonths(now)

    fun normalize(value: String): String? {
        val normalized = value.trim().replace("閏", "闰").replace("臘", "腊")
        val label = if (normalized.endsWith("初一")) normalized.removeSuffix("初一") else normalized.takeLast(2)
        return label.takeIf { it.isNotEmpty() && labelPattern.matches(it) }
    }

    fun isValidMonth(dates: Map<String, String>, month: YearMonth): Boolean {
        if (dates.size != month.lengthOfMonth()) return false
        return (1..month.lengthOfMonth()).all { day ->
            val label = dates[month.atDay(day).toString()]
            label != null && labelPattern.matches(label)
        }
    }

    fun isFresh(lastSyncEpochDay: Long?, now: LocalDate = LocalDate.now()): Boolean =
        lastSyncEpochDay != null && now.toEpochDay() - lastSyncEpochDay in 0 until SYNC_INTERVAL_DAYS
}

class HkoLunarCalendar @Inject constructor(@ApplicationContext context: Context) {
    private val appContext = context.applicationContext
    private val dataStore = appContext.lunarDataStore
    private val legacyPrefs = appContext.getSharedPreferences("myschedule", Context.MODE_PRIVATE)
    private val mutex = Mutex()

    suspend fun load(): Map<String, String> = withContext(Dispatchers.IO) {
        migrateLegacyCacheIfNeeded()
        val bundled = runCatching {
            appContext.assets.open("lunar_dates.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
                .let(::JSONObject).let { obj -> obj.keys().asSequence().associateWith { obj.getString(it) } }
        }.getOrDefault(emptyMap())
        (bundled + readCache()).filterKeys { date ->
            runCatching { LunarSyncPolicy.isSupported(YearMonth.parse(date.take(7))) }.getOrDefault(false)
        }
    }

    suspend fun fetchMonth(month: YearMonth): LunarSyncResult {
        if (!LunarSyncPolicy.isSupported(month)) return LunarSyncResult(false, emptyMap())
        return mutex.withLock {
            migrateLegacyCacheIfNeeded()
            val today = LocalDate.now()
            if (LunarSyncPolicy.isFresh(readSyncDays()[month.toString()], today)) {
                return@withLock LunarSyncResult(false, emptyMap())
            }
            coroutineScope {
                val gate = kotlinx.coroutines.sync.Semaphore(4)
                val results = (1..month.lengthOfMonth()).map { day ->
                    async(Dispatchers.IO) {
                        gate.withPermit {
                            val date = month.atDay(day)
                            runCatching { fetchDate(date) }.getOrNull()
                        }
                    }
                }.awaitAll().filterNotNull().toMap()
                if (!LunarSyncPolicy.isValidMonth(results, month)) {
                    LunarSyncResult(false, emptyMap(), "农历数据不完整，已保留原有缓存")
                } else {
                    val cache = (readCache() + results).filterKeys { key ->
                        runCatching { LunarSyncPolicy.isSupported(YearMonth.parse(key.take(7))) }.getOrDefault(false)
                    }
                    val syncDays = readSyncDays().filterKeys { key ->
                        runCatching { LunarSyncPolicy.isSupported(YearMonth.parse(key)) }.getOrDefault(false)
                    } + (month.toString() to today.toEpochDay())
                    dataStore.edit { prefs ->
                        prefs[lunarCacheKey] = LunarCacheCodec.encodeDates(cache)
                        prefs[lunarSyncKey] = LunarCacheCodec.encodeSyncDays(syncDays)
                    }
                    LunarSyncResult(true, results)
                }
            }
        }
    }

    private fun fetchDate(date: LocalDate): Pair<String, String>? {
        val connection = URL("https://data.weather.gov.hk/weatherAPI/opendata/lunardate.php?date=$date")
            .openConnection() as? HttpURLConnection ?: return null
        return try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 5000
            connection.readTimeout = 7000
            connection.setRequestProperty("Accept", "application/json")
            if (connection.responseCode !in 200..299) return null
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val label = LunarSyncPolicy.normalize(JSONObject(body).optString("LunarDate")) ?: return null
            date.toString() to label
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun migrateLegacyCacheIfNeeded() {
        dataStore.edit { prefs ->
            if (prefs[lunarCacheKey] == null) {
                prefs[lunarCacheKey] = legacyPrefs.getString(CACHE_KEY, "{}") ?: "{}"
            }
            if (prefs[lunarSyncKey] == null) {
                prefs[lunarSyncKey] = legacyPrefs.getString(SYNC_KEY, "{}") ?: "{}"
            }
        }
    }

    private suspend fun readCache(): Map<String, String> = runCatching {
        LunarCacheCodec.decodeDates(dataStore.data.first()[lunarCacheKey] ?: "{}")
    }.getOrDefault(emptyMap())

    private suspend fun readSyncDays(): Map<String, Long> = runCatching {
        LunarCacheCodec.decodeSyncDays(dataStore.data.first()[lunarSyncKey] ?: "{}")
    }.getOrDefault(emptyMap())
    companion object {
        private const val CACHE_KEY = "hko_lunar_api_cache"
        private const val SYNC_KEY = "hko_lunar_month_sync"
    }
}
