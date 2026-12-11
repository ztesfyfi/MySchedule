package com.ztesfyfi.myschedule

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ztesfyfi.myschedule.data.ScheduleData
import com.ztesfyfi.myschedule.data.ScheduleRepository
import com.ztesfyfi.myschedule.data.Shift
import com.ztesfyfi.myschedule.lunar.HkoLunarCalendar
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ScheduleUiState(
    val data: ScheduleData = ScheduleData(),
    val lunarDates: Map<String, String> = emptyMap(),
    val syncingLunar: Boolean = false,
    val message: String? = null
)

class ScheduleViewModel(context: Context) : ViewModel() {
    private val repository = ScheduleRepository(context)
    private val lunar = HkoLunarCalendar(context)
    private val localState = MutableStateFlow(ScheduleUiState())

    val state = combine(repository.data, localState) { data, local ->
        local.copy(data = data)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ScheduleUiState())

    init {
        viewModelScope.launch { localState.value = localState.value.copy(lunarDates = lunar.load()) }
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
    fun deleteShift(id: String, replacementId: String) = action { repository.deleteShift(id, replacementId) }
    fun saveCycle(cycle: List<String>, durationDays: Int, anchor: LocalDate?) = action {
        repository.saveCycle(cycle, durationDays, anchor)
    }
    fun setOverride(date: LocalDate, shiftId: String?) = action { repository.setOverride(date, shiftId) }
    fun restoreOverrides(dates: Collection<LocalDate>) = action { repository.restoreOverrides(dates) }
    fun export(data: ScheduleData): String = repository.export(data)
    fun importBackup(json: String) = action { repository.importBackup(json) }

    fun consumeMessage() { localState.value = localState.value.copy(message = null) }

    private fun action(block: suspend () -> ScheduleData) {
        viewModelScope.launch {
            runCatching { block() }.onSuccess {
                localState.value = localState.value.copy(message = "已保存")
            }.onFailure {
                localState.value = localState.value.copy(message = it.message ?: "操作失败，请重试")
            }
        }
    }

    class Factory(private val context: Context) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(ScheduleViewModel::class.java))
            return ScheduleViewModel(context.applicationContext) as T
        }
    }
}
