package com.ztesfyfi.myschedule.data

import android.content.Context
import com.ztesfyfi.myschedule.reminder.ReminderScheduler
import com.ztesfyfi.myschedule.widget.ScheduleWidgetUpdater
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

internal const val CURRENT_SCHEDULE_SCHEMA = 2
internal val Context.scheduleDataStore by preferencesDataStore(name = "schedule_v2")

internal suspend fun readScheduleSnapshot(context: Context): ScheduleData {
    val values = context.scheduleDataStore.data.first()
    val schema = values[intPreferencesKey("schema_version")]
    val payload = values[stringPreferencesKey("schedule_json")]
    if ((schema == null || schema == 0) && payload == null) return ScheduleData()
    require(schema == 2) { "排班数据版本异常（" + (schema?.toString() ?: "缺失") + "），已停止读取以保护原数据" }
    return ScheduleCodec.decode(requireNotNull(payload) { "排班数据内容缺失，已停止读取以保护原数据" })
}
private val schemaKey = intPreferencesKey("schema_version")
private val payloadKey = stringPreferencesKey("schedule_json")

class ScheduleRepository @Inject constructor(@ApplicationContext private val context: Context) {
    private val dataStore = context.scheduleDataStore
    private val mutableLoadError = MutableStateFlow<String?>(null)
    val loadError = mutableLoadError.asStateFlow()

    val data: Flow<ScheduleData> = dataStore.data
        .onStart { migrateLegacyIfNeeded() }
        .map { prefs ->
            decode(prefs[schemaKey], prefs[payloadKey]).also { mutableLoadError.value = null }
        }
        .catch { error ->
            mutableLoadError.value = "排班数据读取失败，当前已进入只读保护：" + (error.message ?: "未知错误") + "。请勿清除应用数据，保留现有数据并联系反馈。"
            emit(ScheduleData())
        }
        .distinctUntilChanged()

    suspend fun refreshWidget() {
        if (mutableLoadError.value != null) return
        runCatching {
            migrateLegacyIfNeeded()
            ScheduleWidgetUpdater.update(context)
        }.onFailure { error ->
            mutableLoadError.value = "排班数据读取失败，当前已进入只读保护：" +
                (error.message ?: "未知错误") + "。请勿清除应用数据，保留现有数据并联系反馈。"
        }
    }

    private suspend fun migrateLegacyIfNeeded() {
        var migratedLegacyPreferences = false
        dataStore.edit { prefs ->
            val storedSchema = prefs[schemaKey] ?: 0
            if (storedSchema >= CURRENT_SCHEMA) return@edit
            if (prefs[payloadKey] != null) {
                error("排班数据版本与内容不匹配，已停止迁移以保护原数据")
            }
            val legacy = context.getSharedPreferences("myschedule", Context.MODE_PRIVATE)
            if (!legacy.contains("shifts") && !legacy.contains("cycle")) {
                prefs[schemaKey] = CURRENT_SCHEMA
                prefs[payloadKey] = encode(ScheduleData())
                migratedLegacyPreferences = true
                return@edit
            }
            val oldNames = legacy.getString("shifts", "休息,早班,中班,夜班,出夜")
                .orEmpty().split(",").map(String::trim).filter(String::isNotEmpty).distinct()
            val names = oldNames.ifEmpty { listOf("休息") }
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
                    obj.keys().asSequence().associateWith { date -> obj.getString(date) }
                        .let { legacyOverridesForNames(names, it) }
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
            migratedLegacyPreferences = true
        }
        // Remove only the legacy keys after DataStore has committed the migrated payload.
        // If this cleanup fails, schema_version prevents a second migration and the
        // remaining SharedPreferences values are harmless stale copies.
        if (migratedLegacyPreferences) {
            context.getSharedPreferences("myschedule", Context.MODE_PRIVATE).edit()
                .remove("shifts")
                .remove("cycle")
                .remove("shiftColors")
                .remove("overrides")
                .remove("anchor")
                .remove("cycleDaysLimit")
                .commit()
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

    suspend fun deleteShift(id: String, replacementId: String): ScheduleData = transform(rescheduleReminders = false) { current ->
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
        val anchor = newAnchor ?: current.anchor
        val endExclusive = anchor.plusDays(durationDays.toLong())
        val retainedOverrides = current.overrides.filter { (dateText, _) ->
            runCatching { LocalDate.parse(dateText) }.getOrNull()?.let { date ->
                !date.isBefore(anchor) && date.isBefore(endExclusive)
            } == true
        }
        current.copy(
            cycle = cycle,
            durationDays = durationDays,
            anchor = anchor,
            overrides = retainedOverrides
        )
    }

    suspend fun setOverride(date: LocalDate, shiftId: String?): ScheduleData = transform { current ->
        if (shiftId != null) {
            val offset = java.time.temporal.ChronoUnit.DAYS.between(current.anchor, date)
            if (offset < 0 || offset >= current.durationDays) error("排班范围外不能设置单日调整")
        }
        val key = date.toString()
        val next = if (shiftId == null) current.overrides - key else current.overrides + (key to shiftId)
        if (shiftId != null && current.shiftById(shiftId) == null) error("无效班次")
        current.copy(overrides = next)
    }

    suspend fun restoreOverrides(dates: Collection<LocalDate>): ScheduleData = transform { current ->
        current.copy(overrides = current.overrides - dates.map(LocalDate::toString).toSet())
    }

    fun export(data: ScheduleData, reminders: Map<String, ShiftReminderConfig> = emptyMap()): String {
        check(mutableLoadError.value == null) { "排班数据读取异常，已禁止导出默认占位数据；请保留应用数据并联系反馈" }
        return ScheduleBackupCodec.encode(data, reminders.filterKeys { id -> data.shifts.any { it.id == id } })
    }

    internal suspend fun importBackup(json: String): ScheduleBackupContents {
        val imported = ScheduleBackupCodec.decode(json)
        val schedule = imported.schedule.validateAndGet()
        val validIds = schedule.shifts.map { it.id }.toSet()
        return imported.copy(
            schedule = schedule,
            reminders = imported.reminders.filterKeys { it in validIds }
        )
    }

    /** Replaces schedule data without touching reminder settings; used by coordinated restore/rollback. */
    internal suspend fun replaceSchedule(data: ScheduleData): ScheduleData =
        transform(rescheduleReminders = false) { data.validateAndGet() }

    private suspend fun transform(
        rescheduleReminders: Boolean = true,
        block: (ScheduleData) -> ScheduleData
    ): ScheduleData {
        check(mutableLoadError.value == null) { "排班数据异常，当前处于只读保护，不能修改或覆盖原数据" }
        migrateLegacyIfNeeded()
        var result: ScheduleData? = null
        dataStore.edit { prefs ->
            val next = block(decode(prefs[schemaKey], prefs[payloadKey])).validateAndGet()
            prefs[schemaKey] = CURRENT_SCHEMA
            prefs[payloadKey] = encode(next)
            result = next
        }
        val saved = checkNotNull(result)
        // Refresh Glance only after DataStore has committed the new schedule.
        runCatching { ScheduleWidgetUpdater.update(context) }
        if (rescheduleReminders) ReminderScheduler.rescheduleIfEnabled(context)
        return saved
    }

    companion object {
        private const val CURRENT_SCHEMA = CURRENT_SCHEDULE_SCHEMA

        private fun stableId(name: String): String = ScheduleCodec.stableId(name)

        fun encode(data: ScheduleData): String = ScheduleCodec.encode(data)

        fun decode(root: JSONObject): ScheduleData = ScheduleCodec.decode(root)

        private fun decode(schema: Int?, payload: String?): ScheduleData {
            if ((schema == null || schema == 0) && payload == null) return ScheduleData()
            require(schema == CURRENT_SCHEMA) {
                "排班数据版本异常（" + (schema?.toString() ?: "缺失") + "），当前版本无法安全读取"
            }
            return ScheduleCodec.decode(requireNotNull(payload) { "排班数据内容缺失" })
        }
    }
}

internal fun legacyShiftIdForName(names: List<String>, name: String): String? =
    names.firstOrNull { it == name }?.let(ScheduleCodec::stableId)

internal fun legacyOverridesForNames(names: List<String>, overridesByDate: Map<String, String>): Map<String, String> =
    overridesByDate.mapNotNull { (date, shiftName) ->
        legacyShiftIdForName(names, shiftName)?.let { stableId -> date to stableId }
    }.toMap()

private fun ScheduleData.validateAndGet(): ScheduleData = also { it.validate() }
