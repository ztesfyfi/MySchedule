package com.ztesfyfi.myschedule.data

/** Pure transformations used by the coordinated shift-deletion workflow. */
internal object ShiftDeletionPolicy {
    fun apply(data: ScheduleData, shiftId: String, replacementId: String): ScheduleData {
        require(data.shifts.size > 1) { "至少保留一个班次" }
        val validIds = data.shifts.map { it.id }.toSet()
        require(shiftId in validIds && replacementId in validIds && shiftId != replacementId) {
            "请选择有效的替代班次"
        }
        return data.copy(
            shifts = data.shifts.filterNot { it.id == shiftId },
            cycle = data.cycle.map { if (it == shiftId) replacementId else it },
            overrides = data.overrides.mapValues { (_, value) ->
                if (value == shiftId) replacementId else value
            }
        )
    }

    fun retainReminderConfigs(
        configs: Map<String, ShiftReminderConfig>,
        remainingShiftIds: Set<String>
    ): Map<String, ShiftReminderConfig> = configs.filterKeys { it.isNotBlank() && it in remainingShiftIds }
}
