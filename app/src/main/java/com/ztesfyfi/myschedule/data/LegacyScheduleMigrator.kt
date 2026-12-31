package com.ztesfyfi.myschedule.data

import java.time.LocalDate
import org.json.JSONObject

/**
 * Pure conversion of the pre-DataStore SharedPreferences schedule into the current
 * domain model. Android storage access stays in ScheduleRepository; legacy parsing
 * and business mapping live here and can be tested without a Context.
 */
internal object LegacyScheduleMigrator {
    fun migrate(
        shiftsCsv: String?,
        cycleCsv: String?,
        shiftColorsJson: String?,
        overridesJson: String?,
        anchorText: String?,
        durationDays: Int
    ): ScheduleData {
        val oldNames = shiftsCsv.orEmpty()
            .ifBlank { "休息,早班,中班,夜班,出夜" }
            .split(",")
            .map(String::trim)
            .filter(String::isNotEmpty)
            .distinct()
        val names = oldNames.ifEmpty { listOf("休息") }
        val oldColors = runCatching {
            JSONObject(shiftColorsJson ?: "{}").let { obj ->
                obj.keys().asSequence().associateWith { obj.getLong(it) }
            }
        }.getOrDefault(emptyMap())
        val defaults = listOf(
            Triple("休息", "", ""),
            Triple("早班", "07:00", "15:00"),
            Triple("中班", "15:00", "22:00"),
            Triple("夜班", "22:00", "07:00"),
            Triple("出夜", "", "")
        )
        val shifts = names.map { name ->
            val time = defaults.firstOrNull { it.first == name }
            Shift(
                ScheduleCodec.stableId(name),
                name,
                time?.second.orEmpty(),
                time?.third.orEmpty(),
                oldColors[name] ?: 0xFF777777
            )
        }
        val cycle = cycleCsv.orEmpty().split(",")
            .map(String::trim)
            .filter { it in names }
            .map(ScheduleCodec::stableId)
        val overrides = runCatching {
            val root = JSONObject(overridesJson ?: "{}")
            val byDate = root.keys().asSequence().associateWith { root.getString(it) }
            legacyOverridesForNames(names, byDate)
        }.getOrDefault(emptyMap())

        return ScheduleData(
            shifts = shifts,
            cycle = cycle,
            anchor = runCatching { LocalDate.parse(anchorText) }.getOrDefault(LocalDate.now()),
            durationDays = durationDays.coerceIn(1, 3650),
            overrides = overrides
        ).let { data ->
            // Preserve the historical empty-cycle fallback while validating migrated data.
            data.copy(cycle = data.cycle.ifEmpty { listOf(data.shifts.first().id) }).also { it.validate() }
        }
    }
}
