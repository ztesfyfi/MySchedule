package com.ztesfyfi.myschedule.data

import android.content.Context
import com.ztesfyfi.myschedule.reminder.ReminderScheduler
import com.ztesfyfi.myschedule.widget.ScheduleWidgetUpdater
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import java.io.IOException
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.json.JSONObject

internal val Context.scheduleDataStore by preferencesDataStore(name = "schedule_v2")
private val schemaKey = intPreferencesKey("schema_version")
private val payloadKey = stringPreferencesKey("schedule_json")

/** Versioned backup envelope. The inner schedule payload remains owned by ScheduleCodec. */
internal object ScheduleBackupCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    @Serializable
    private data class BackupEnvelope(
        val format: String,
        val version: Int,
        val data: JsonObject
    )

    fun encode(data: ScheduleData): String = json.encodeToString(
        BackupEnvelope(
            format = "myschedule",
            version = 2,
            data = json.parseToJsonElement(ScheduleCodec.encode(data)).jsonObject
        )
    )

    fun decode(payload: String): ScheduleData {
        val envelope = runCatching { json.decodeFromString<BackupEnvelope>(payload) }
            .getOrElse {
                // Compatibility with older backups emitted through org.json.
                val root = JSONObject(payload)
                require(root.optString("format") == "myschedule" && root.optInt("version") in 1..2) {
                    "不是有效的我的排班备份文件，或版本暂不支持"
                }
                return ScheduleCodec.decode(root.getJSONObject("data"))
            }
        require(envelope.format == "myschedule" && envelope.version in 1..2) {
            "不是有效的我的排班备份文件，或版本暂不支持"
        }
        return ScheduleCodec.decode(envelope.data.toString())
    }
}

class ScheduleRepository @Inject constructor(@ApplicationContext private val context: Context) {
    private val dataStore = context.scheduleDataStore

    val data: Flow<ScheduleData> = dataStore.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .onStart { migrateLegacyIfNeeded() }
        .map { prefs ->
            val current = runCatching { decode(prefs[schemaKey], prefs[payloadKey]) }.getOrDefault(ScheduleData())
            runCatching { ScheduleWidgetUpdater.update(context, current) }
            current
        }

    private suspend fun migrateLegacyIfNeeded() {
        dataStore.edit { prefs ->
            if ((prefs[schemaKey] ?: 0) >= CURRENT_SCHEMA) return@edit
            val legacy = context.getSharedPreferences("myschedule", Context.MODE_PRIVATE)
            if (!legacy.contains("shifts") && !legacy.contains("cycle")) {
                prefs[schemaKey] = CURRENT_SCHEMA
                prefs[payloadKey] = encode(ScheduleData())
                return@edit
            }
            val oldNames = legacy.getString("shifts", "休息,早班,中班,夜班,出夜")
                .orEmpty().split(",").map(String::trim).filter(String::isNotEmpty).distinct()
            val names = oldNames.ifEmpty { listOf("休息") }
            val ids = names.associate { stableId(it) to it }
            val oldColors = runCatching {
                legacy.getString("shiftColors", "{}")!!.let(::JSONObject).let { obj ->
                    obj.keys().asSequence().associateWith { obj.getLong(it) }
                }
            }.getOrDefault(emptyMap())
            val defaults = listOf(
                Triple("休息", "", ""), Triple("早班", "07:00", "15:00"),
                Triple("中班", "15:00", "22:00"), Triple("夜班", "22:00", "07:00"), Triple("出夜", "", "")
            )
            val shifts = names.map { name ->
                val time = defaults.firstOrNull { it.first == name }
                Shift(stableId(name), name, time?.second.orEmpty(), time?.third.orEmpty(), oldColors[name] ?: 0xFF777777)
            }
            val oldCycle = legacy.getString("cycle", "").orEmpty().split(",").map(String::trim)
                .filter { it in names }.map(::stableId)
            val overrides = runCatching {
                legacy.getString("overrides", "{}")!!.let(::JSONObject).let { obj ->
                    obj.keys().asSequence().mapNotNull { date ->
                        val name = obj.getString(date)
                        ids[name]?.let { date to it }
                    }.toMap()
                }
            }.getOrDefault(emptyMap())
            val migrated = ScheduleData(
                shifts = shifts,
                cycle = oldCycle,
                anchor = runCatching { LocalDate.parse(legacy.getString("anchor", null)) }
                    .getOrDefault(LocalDate.now()),
                durationDays = legacy.getInt("cycleDaysLimit", 365).coerceIn(1, 3650),
                overrides = overrides
            ).validateAndGet()
            prefs[schemaKey] = CURRENT_SCHEMA
            prefs[payloadKey] = encode(migrated)
        }
    }

    suspend fun saveShift(shift: Shift, originalId: String? = null): ScheduleData = transform { current ->
        val old = originalId?.let { id -> current.shifts.firstOrNull { it.id == id } }
            ?: throw IllegalArgumentException("要编辑的班次不存在")
        if (current.shifts.any { it.id != old.id && it.name == shift.name }) error("班次名称不能重复")
        if (shift.name.isBlank() || shift.name.length > 20 || ',' in shift.name || '\n' in shift.name) {
            error("班次名称应为 1–20 个字符，且不能包含逗号或换行")
        }
        current.copy(
            shifts = current.shifts.map { if (it.id == old.id) shift.copy(id = old.id) else it },
            cycle = current.cycle.map { if (it == old.id) shift.id else it },
            overrides = current.overrides.mapValues { if (it.value == old.id) shift.id else it.value }
        )
    }

    suspend fun addShift(shift: Shift): ScheduleData = transform { current ->
        if (current.shifts.any { it.name == shift.name }) error("班次名称不能重复")
        if (shift.name.isBlank() || shift.name.length > 20 || ',' in shift.name || '\n' in shift.name) {
            error("班次名称应为 1–20 个字符，且不能包含逗号或换行")
        }
        current.copy(shifts = current.shifts + shift.copy(id = UUID.randomUUID().toString()))
    }

    suspend fun deleteShift(id: String, replacementId: String): ScheduleData = transform { current ->
        if (current.shifts.size <= 1) error("至少保留一个班次")
        if (id !in current.shifts.map { it.id } || replacementId !in current.shifts.map { it.id } || id == replacementId) {
            error("请选择有效的替代班次")
        }
        current.copy(
            shifts = current.shifts.filterNot { it.id == id },
            cycle = current.cycle.map { if (it == id) replacementId else it },
            overrides = current.overrides.mapValues { if (it.value == id) replacementId else it.value }
        )
    }

    suspend fun saveCycle(cycle: List<String>, durationDays: Int, newAnchor: LocalDate?): ScheduleData = transform { current ->
        if (cycle.isEmpty()) error("循环班表不能为空")
        if (durationDays !in 1..3650) error("排班持续天数应在 1–3650 天之间")
        if (cycle.any { id -> current.shifts.none { it.id == id } }) error("循环班表包含无效班次")
        current.copy(cycle = cycle, durationDays = durationDays, anchor = newAnchor ?: current.anchor)
    }

    suspend fun setOverride(date: LocalDate, shiftId: String?): ScheduleData = transform { current ->
        val key = date.toString()
        val next = if (shiftId == null) current.overrides - key else current.overrides + (key to shiftId)
        if (shiftId != null && current.shiftById(shiftId) == null) error("无效班次")
        current.copy(overrides = next)
    }

    suspend fun restoreOverrides(dates: Collection<LocalDate>): ScheduleData = transform { current ->
        current.copy(overrides = current.overrides - dates.map(LocalDate::toString).toSet())
    }

    fun export(data: ScheduleData): String = ScheduleBackupCodec.encode(data)

    suspend fun importBackup(json: String): ScheduleData {
        val imported = ScheduleBackupCodec.decode(json).validateAndGet()
        return transform { imported }
    }

    private suspend fun transform(block: (ScheduleData) -> ScheduleData): ScheduleData {
        migrateLegacyIfNeeded()
        var result: ScheduleData? = null
        dataStore.edit { prefs ->
            val next = block(decode(prefs[schemaKey], prefs[payloadKey])).validateAndGet()
            prefs[schemaKey] = CURRENT_SCHEMA
            prefs[payloadKey] = encode(next)
            result = next
        }
        ReminderScheduler.rescheduleIfEnabled(context)
        return checkNotNull(result)
    }

    companion object {
        private const val CURRENT_SCHEMA = 2

        private fun stableId(name: String): String = ScheduleCodec.stableId(name)

        fun encode(data: ScheduleData): String = ScheduleCodec.encode(data)

        fun decode(root: JSONObject): ScheduleData = ScheduleCodec.decode(root)

        private fun decode(schema: Int?, payload: String?): ScheduleData =
            if (schema == CURRENT_SCHEMA && payload != null) ScheduleCodec.decode(payload) else ScheduleData()
    }
}

private fun ScheduleData.validateAndGet(): ScheduleData = also { it.validate() }
