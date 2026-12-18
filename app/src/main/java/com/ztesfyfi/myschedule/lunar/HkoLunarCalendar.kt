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

    suspend fun load(): Map<String, String> = withContext(Dispatchers.IO) {
        migrateLegacyCacheIfNeeded()
        val legacyBundled = runCatching {
            appContext.assets.open("lunar_dates.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
                .let(::JSONObject).let { obj -> obj.keys().asSequence().associateWith { obj.getString(it) } }
        }.getOrDefault(emptyMap())
        val monthIndex = loadBundledMonthIndex()
        val bundled = if (monthIndex.isNotEmpty()) monthIndex else legacyBundled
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

    private fun loadBundledMonthIndex(): Map<String, String> = runCatching {
        val lines = appContext.assets.open("lunar_months.txt").bufferedReader(Charsets.UTF_8).use { it.readLines() }
        val months = lines.asSequence()
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .map { line ->
                val fields = line.split('|')
                require(fields.size == 5) { "农历月份索引格式错误" }
                val start = LocalDate.parse(fields[0])
                val year = fields[1].toInt()
                val month = fields[2].toInt()
                val leap = fields[3] == "1"
                val days = fields[4].toInt()
                require(month in 1..12 && days in 29..30)
                Triple(start, LunarMonthInfo(year, month, leap, days), line)
            }.toList()
        require(months.isNotEmpty())
        buildMap {
            months.forEach { (start, info, _) ->
                val monthName = when (info.month) {
                    1 -> "正月"; 2 -> "二月"; 3 -> "三月"; 4 -> "四月"
                    5 -> "五月"; 6 -> "六月"; 7 -> "七月"; 8 -> "八月"
                    9 -> "九月"; 10 -> "十月"; 11 -> "冬月"; else -> "腊月"
                }.let { if (info.leap) "闰${it}" else it }
                repeat(info.days) { offset ->
                    val date = start.plusDays(offset.toLong())
                    val day = offset + 1
                    val label = if (day == 1) monthName else lunarDayLabel(day)
                    put(date.toString(), label)
                }
            }
        }
    }.getOrDefault(emptyMap())

    private data class LunarMonthInfo(val year: Int, val month: Int, val leap: Boolean, val days: Int)

    private fun lunarDayLabel(day: Int): String = when (day) {
        in 2..10 -> "初${"二三四五六七八九十"[day - 2]}"
        11 -> "十一"; 12 -> "十二"; 13 -> "十三"; 14 -> "十四"; 15 -> "十五"
        16 -> "十六"; 17 -> "十七"; 18 -> "十八"; 19 -> "十九"; 20 -> "二十"
        in 21..29 -> "廿${"一二三四五六七八九"[day - 21]}"
        30 -> "三十"
        else -> error("Invalid lunar day: $day")
    }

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
