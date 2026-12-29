package com.ztesfyfi.myschedule.lunar

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import java.io.IOException
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request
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
import kotlinx.coroutines.delay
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

    // The bundled month index is verified for the complete 1901–2100 range.
    // Do not cap display or cache access to the current year + two years.
    fun supportedMonths(): ClosedRange<YearMonth> =
        YearMonth.of(1901, 1)..YearMonth.of(2100, 12)

    fun isSupported(month: YearMonth): Boolean = month in supportedMonths()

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

    fun shouldRetryHttp(statusCode: Int): Boolean = statusCode == 429 || statusCode in 500..599

    fun retryDelayMillis(retryIndex: Int): Long =
        (500L shl retryIndex.coerceIn(0, 3)).coerceAtMost(4_000L)
}

class HkoLunarCalendar @Inject constructor(@ApplicationContext context: Context) {
    private val appContext = context.applicationContext
    private val dataStore = appContext.lunarDataStore
    private val legacyPrefs = appContext.getSharedPreferences("myschedule", Context.MODE_PRIVATE)
    private val mutex = Mutex()
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(7, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .build()
    private val bundledLunarDates: Map<String, String> by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        runCatching {
            val supported = LunarSyncPolicy.supportedMonths()
            appContext.assets.open("lunar_months.txt").bufferedReader(Charsets.UTF_8).use {
                LunarMonthIndexCodec.toDailyLabels(
                    it.readText(),
                    rangeStart = supported.start.atDay(1),
                    rangeEnd = supported.endInclusive.atEndOfMonth()
                )
            }
        }.getOrDefault(emptyMap())
    }

    suspend fun load(): Map<String, String> = withContext(Dispatchers.IO) {
        migrateLegacyCacheIfNeeded()
        val bundled = loadBundledMonthIndex()
        (readCache() + bundled).filterKeys { date ->
            runCatching { LunarSyncPolicy.isSupported(YearMonth.parse(date.take(7))) }.getOrDefault(false)
        }
    }

    suspend fun fetchMonth(month: YearMonth): LunarSyncResult {
        if (!LunarSyncPolicy.isSupported(month)) return LunarSyncResult(false, emptyMap())
        val bundledMonth = withContext(Dispatchers.IO) {
            loadBundledMonthIndex().filterKeys { it.startsWith("$month-") }
        }
        if (LunarSyncPolicy.isValidMonth(bundledMonth, month)) {
            return LunarSyncResult(false, bundledMonth)
        }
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

    private fun loadBundledMonthIndex(): Map<String, String> = bundledLunarDates

    private suspend fun fetchDate(date: LocalDate): Pair<String, String>? {
        val request = Request.Builder()
            .url("https://data.weather.gov.hk/weatherAPI/opendata/lunardate.php?date=$date")
            .header("Accept", "application/json")
            .get()
            .build()

        repeat(3) { attempt ->
            try {
                httpClient.newCall(request).execute().use { response ->
                    if (response.isSuccessful) {
                        val body = response.body?.string() ?: return null
                        val label = runCatching {
                            LunarSyncPolicy.normalize(JSONObject(body).optString("LunarDate"))
                        }.getOrNull() ?: return null
                        return date.toString() to label
                    }
                    if (!LunarSyncPolicy.shouldRetryHttp(response.code)) return null
                }
            } catch (_: IOException) {
                if (attempt == 2) return null
            }
            if (attempt < 2) delay(LunarSyncPolicy.retryDelayMillis(attempt))
        }
        return null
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
