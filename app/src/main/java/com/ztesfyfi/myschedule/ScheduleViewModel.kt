package com.ztesfyfi.myschedule

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ztesfyfi.myschedule.data.ScheduleData
import com.ztesfyfi.myschedule.data.DisplaySettings
import com.ztesfyfi.myschedule.data.DisplaySettingsRepository
import com.ztesfyfi.myschedule.data.ReminderRepository
import com.ztesfyfi.myschedule.data.ReminderSyncException
import com.ztesfyfi.myschedule.data.ReminderSettings
import com.ztesfyfi.myschedule.data.ShiftReminderConfig
import com.ztesfyfi.myschedule.data.ScheduleRepository
import com.ztesfyfi.myschedule.data.Shift
import com.ztesfyfi.myschedule.lunar.HkoLunarCalendar
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

enum class ScheduleDialog { CYCLE, DAY_ADJUST, ADD_SHIFT, EDIT_SHIFT, DELETE_SHIFT, IMPORT_CONFIRM }

data class ScheduleUiState(
    val data: ScheduleData = ScheduleData(),
    val lunarDates: Map<String, String> = emptyMap(),
    val syncingLunar: Boolean = false,
    val message: String? = null,
    val displaySettings: DisplaySettings = DisplaySettings(),
    val reminderSettings: ReminderSettings = ReminderSettings(),
    val dialog: ScheduleDialog? = null,
    val dialogShiftId: String? = null,
    val pendingImport: String? = null,
    val scheduleReadOnlyWarning: String? = null
)

@HiltViewModel
class ScheduleViewModel @Inject constructor(
    private val repository: ScheduleRepository,
    private val lunar: HkoLunarCalendar,
    private val displaySettingsRepository: DisplaySettingsRepository,
    private val reminderRepository: ReminderRepository
) : ViewModel() {
    private val localState = MutableStateFlow(ScheduleUiState())

    val state = combine(
        repository.data,
        displaySettingsRepository.settings,
        reminderRepository.settings,
        localState,
        repository.loadError
    ) { data, settings, reminder, local, loadError ->
        local.copy(
            data = data,
            displaySettings = settings,
            reminderSettings = reminder,
            scheduleReadOnlyWarning = loadError
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ScheduleUiState())

    init {
        viewModelScope.launch { localState.value = localState.value.copy(lunarDates = lunar.load()) }
        viewModelScope.launch { repository.refreshWidget() }
        viewModelScope.launch {
            try {
                reminderRepository.rescheduleOnStartup()
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                localState.value = localState.value.copy(
                    message = "后台提醒同步失败：${failure.message ?: "请稍后重试"}"
                )
            }
        }
    }

    fun syncLunar(month: YearMonth) {
        viewModelScope.launch {
            localState.value = localState.value.copy(syncingLunar = true)
            val result = lunar.fetchMonth(month)
            localState.value = localState.value.copy(
                lunarDates = if (result.dates.isNotEmpty()) localState.value.lunarDates + result.dates else localState.value.lunarDates,
                syncingLunar = false,
                message = result.error ?: if (result.synchronized) "已与香港天文台同步农历" else null
            )
        }
    }

    fun addShift(shift: Shift) = action { repository.addShift(shift) }
    fun saveShift(shift: Shift, originalId: String?) = action { repository.saveShift(shift, originalId) }
    fun deleteShift(id: String, replacementId: String) {
        viewModelScope.launch {
            val oldSchedule = repository.data.first()
            val oldReminders = reminderRepository.settings.first()
            try {
                val updated = repository.deleteShift(id, replacementId)
                try {
                    reminderRepository.retainShiftIds(updated.shifts.map { it.id }.toSet())
                } catch (failure: CancellationException) {
                    rollbackScheduleAndReminders(oldSchedule, oldReminders).forEach(failure::addSuppressed)
                    throw failure
                } catch (failure: Exception) {
                    val rollbackErrors = rollbackScheduleAndReminders(oldSchedule, oldReminders)
                    if (rollbackErrors.isNotEmpty()) {
                        throw IllegalStateException(
                            "提醒清理失败，且数据回滚未完全成功；请立即导出备份并检查提醒设置",
                            failure
                        ).also { error -> rollbackErrors.forEach(error::addSuppressed) }
                    }
                    throw IllegalStateException("提醒清理失败，已恢复原班次和提醒配置", failure)
                }
                localState.value = localState.value.copy(message = "班次已删除，相关提醒配置已清理")
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                localState.value = localState.value.copy(message = failure.message ?: "删除班次失败")
            }
        }
    }
    fun saveCycle(cycle: List<String>, durationDays: Int, anchor: LocalDate?) = action {
        repository.saveCycle(cycle, durationDays, anchor)
    }
    fun setOverride(date: LocalDate, shiftId: String?) = action { repository.setOverride(date, shiftId) }
    fun restoreOverrides(dates: Collection<LocalDate>) = action { repository.restoreOverrides(dates) }
    fun export(data: ScheduleData, reminders: Map<String, ShiftReminderConfig>): String =
        repository.export(data, reminders)

    fun importBackup(json: String) {
        viewModelScope.launch {
            val oldSchedule = repository.data.first()
            val oldReminders = reminderRepository.settings.first()
            try {
                val imported = repository.importBackup(json)
                try {
                    repository.replaceSchedule(imported.schedule)
                    reminderRepository.replaceAll(
                        imported.reminders,
                        imported.schedule.shifts.map { it.id }.toSet()
                    )
                } catch (failure: CancellationException) {
                    rollbackScheduleAndReminders(oldSchedule, oldReminders).forEach(failure::addSuppressed)
                    throw failure
                } catch (failure: Exception) {
                    val rollbackErrors = rollbackScheduleAndReminders(oldSchedule, oldReminders)
                    if (rollbackErrors.isNotEmpty()) {
                        throw IllegalStateException(
                            "备份导入失败，且数据回滚未完全成功；请立即导出当前数据并检查班次及提醒",
                            failure
                        ).also { error -> rollbackErrors.forEach(error::addSuppressed) }
                    }
                    throw IllegalStateException("备份导入失败，已恢复原排班和提醒配置", failure)
                }
                localState.value = localState.value.copy(message = "备份恢复成功（含班次提醒配置）")
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                localState.value = localState.value.copy(message = failure.message ?: "备份恢复失败")
            }
        }
    }

    private suspend fun rollbackScheduleAndReminders(
        schedule: ScheduleData,
        reminders: ReminderSettings
    ): List<Throwable> = withContext(NonCancellable) {
        val errors = mutableListOf<Throwable>()
        try {
            repository.replaceSchedule(schedule)
        } catch (failure: Throwable) {
            errors.add(failure)
        }
        try {
            reminderRepository.replaceAll(
                reminders.byShift,
                schedule.shifts.map { it.id }.toSet(),
                reminders.legacyEnabled,
                reminders.legacyMinutesBefore
            )
        } catch (failure: Throwable) {
            errors.add(failure)
        }
        errors
    }

    fun showDialog(dialog: ScheduleDialog, shiftId: String? = null) {
        localState.value = localState.value.copy(dialog = dialog, dialogShiftId = shiftId)
    }

    fun dismissDialog() {
        localState.value = localState.value.copy(dialog = null, dialogShiftId = null, pendingImport = null)
    }

    fun setPendingImport(json: String?) {
        localState.value = localState.value.copy(
            pendingImport = json,
            dialog = if (json == null) null else ScheduleDialog.IMPORT_CONFIRM
        )
    }

    fun reportMessage(message: String) {
        localState.value = localState.value.copy(message = message)
    }

    fun saveReminder(shiftId: String, config: ShiftReminderConfig) = viewModelScope.launch {
        try {
            reminderRepository.save(shiftId, config)
            localState.value = localState.value.copy(message = "提醒设置已保存")
        } catch (failure: CancellationException) {
            throw failure
        } catch (failure: ReminderSyncException) {
            localState.value = localState.value.copy(
                message = failure.message ?: "提醒设置已保存，但后台提醒同步失败"
            )
        } catch (failure: Exception) {
            localState.value = localState.value.copy(
                message = "提醒设置保存失败：${failure.message ?: "请稍后重试"}"
            )
        }
    }

    fun setDateFontSize(value: Float) = viewModelScope.launch { displaySettingsRepository.setDateFontSize(value) }
    fun setLunarFontSize(value: Float) = viewModelScope.launch { displaySettingsRepository.setLunarFontSize(value) }
    fun setShiftFontSize(value: Float) = viewModelScope.launch { displaySettingsRepository.setShiftFontSize(value) }
    fun setThemeMode(value: String) = viewModelScope.launch { displaySettingsRepository.setThemeMode(value) }
    fun setCompactCalendar(enabled: Boolean) = viewModelScope.launch { displaySettingsRepository.setCompactCalendar(enabled) }

    fun consumeMessage() { localState.value = localState.value.copy(message = null) }

    private fun action(successMessage: String = "已保存", block: suspend () -> ScheduleData) {
        viewModelScope.launch {
            try {
                block()
                localState.value = localState.value.copy(message = successMessage)
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                localState.value = localState.value.copy(message = failure.message ?: "操作失败，请重试")
            }
        }
    }
}
