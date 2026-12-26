package com.seansun.shentiejingsuan.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.seansun.shentiejingsuan.alarm.CommuteReminderManager
import com.seansun.shentiejingsuan.alarm.ShenTieLiveIslandManager
import com.seansun.shentiejingsuan.core.CommuteProfile
import com.seansun.shentiejingsuan.core.DayWorkOverride
import com.seansun.shentiejingsuan.core.PlanComparisonResult
import com.seansun.shentiejingsuan.core.UniversalMetroPlanner
import com.seansun.shentiejingsuan.core.UserTrackerState
import com.seansun.shentiejingsuan.data.IcsShareHelper
import com.seansun.shentiejingsuan.data.StoreRepository
import com.seansun.shentiejingsuan.widget.ShenTieWidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime

data class UndoBannerEvent(
    val id: Long = System.currentTimeMillis(),
    val label: String,
    val previousTracker: UserTrackerState
)

data class AppUiState(
    val isLoading: Boolean = true,
    val profile: CommuteProfile = CommuteProfile(),
    val tracker: UserTrackerState = UserTrackerState(),
    val result: PlanComparisonResult? = null
)

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val repo = StoreRepository(appContext)

    private val _toast = MutableStateFlow<String?>(null)
    val toast: StateFlow<String?> = _toast.asStateFlow()

    private val _undoEvent = MutableStateFlow<UndoBannerEvent?>(null)
    val undoEvent: StateFlow<UndoBannerEvent?> = _undoEvent.asStateFlow()

    fun dismissUndo() { _undoEvent.value = null }

    fun performUndo() {
        val ev = _undoEvent.value ?: return
        _undoEvent.value = null
        viewModelScope.launch(Dispatchers.IO) {
            repo.restoreTrackerSnapshot(ev.previousTracker)
            syncSideEffects("已撤销：${ev.label}")
        }
    }

    val uiState: StateFlow<AppUiState> = combine(
        repo.profileFlow,
        repo.trackerFlow
    ) { profile, tracker ->
        val result = UniversalMetroPlanner.calculate(profile, tracker, LocalDateTime.now())
        AppUiState(
            isLoading = false,
            profile = profile,
            tracker = tracker,
            result = result
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppUiState())

    fun clearToast() { _toast.value = null }
    fun showToast(msg: String) { _toast.value = msg }

    private fun syncSideEffects(msg: String? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            val (prof, trk) = repo.snapshot()
            if (prof.privacyAccepted) {
                CommuteReminderManager.scheduleOrCancel(appContext, prof, trk)
                ShenTieLiveIslandManager.sync(appContext, prof, trk)
                ShenTieWidgetUpdater.updateAll(appContext)
                if (prof.locationReminderEnabled) {
                    com.seansun.shentiejingsuan.metro.ShenTieLocationGuard.ensureMonitoring(appContext)
                }
            }
            if (msg != null) _toast.value = msg
        }
    }

    fun acceptPrivacy() {
        viewModelScope.launch(Dispatchers.IO) {
            repo.updateProfile { it.copy(privacyAccepted = true) }
            syncSideEffects()
        }
    }

    fun updateProfile(msg: String? = null, transform: (CommuteProfile) -> CommuteProfile) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.updateProfile(transform)
            syncSideEffects(msg)
        }
    }

    fun recordExtraPassSwipe(reason: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val prev = repo.snapshot().second
            repo.recordExtraPassSwipe(reason)
            _undoEvent.value = UndoBannerEvent(label = "已扣减 1 次次票", previousTracker = prev)
            syncSideEffects()
        }
    }

    fun recordAccidentalNormalSwipe(fare: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            val prev = repo.snapshot().second
            repo.recordAccidentalNormalSwipe(fare)
            _undoEvent.value = UndoBannerEvent(label = "已记录误刷普通码 ¥$fare", previousTracker = prev)
            syncSideEffects()
        }
    }

    fun consumeNormalRide(label: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val prev = repo.snapshot().second
            repo.consumeOnePassRide(label)
            _undoEvent.value = UndoBannerEvent(label = "已扣减本趟次票", previousTracker = prev)
            syncSideEffects()
        }
    }

    fun calibratePass(tierRides: Int, price: Int, remaining: Int, actDate: LocalDate, expDate: LocalDate) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.calibrateActivePass(tierRides, price, remaining, actDate, expDate)
            syncSideEffects("计次票余次与到期日已校准，方案已重算")
        }
    }

    fun buyNewPass(tierRides: Int, price: Int, actDate: LocalDate) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.buyAndActivateNewPass(tierRides, price, actDate)
            syncSideEffects("已开启新 ${tierRides} 次票周期")
        }
    }

    fun clearActivePass() {
        viewModelScope.launch(Dispatchers.IO) {
            repo.clearActivePass()
            syncSideEffects("已切回未持票全周期测算模式")
        }
    }

    fun setDayOverride(date: LocalDate, override: DayWorkOverride) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.setDayOverride(date, override)
            syncSideEffects("已更新 $date 作息并重算")
        }
    }

    fun addPlannedLeave(startDate: String, endDate: String, note: String) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.addPlannedLeave(startDate, endDate, note)
            syncSideEffects("已添加休假区间 $startDate 至 $endDate 并重算")
        }
    }

    fun removePlannedLeave(leave: com.seansun.shentiejingsuan.core.PlannedLeave) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.removePlannedLeave(leave)
            syncSideEffects("已移除休假区间并重算")
        }
    }

    fun recordServiceDeskCancellation(station: String, note: String) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.recordServiceDeskCancellation(station, note)
            syncSideEffects("已记入「服务台撤销台账」（0 损失，不扣次）")
        }
    }

    fun setTempTripOverride(fromStation: String, toStation: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val est = com.seansun.shentiejingsuan.core.ShanghaiMetroNetwork.estimateFare(fromStation, toStation)
            repo.setTempTripOverride(fromStation, toStation, est.fareYuan)
            syncSideEffects("已临时改站为 $fromStation→$toStation（¥${est.fareYuan}）")
        }
    }

    fun clearTempTripOverride() {
        viewModelScope.launch(Dispatchers.IO) {
            repo.clearTempTripOverride()
            syncSideEffects("已恢复常规通勤路线")
        }
    }

    fun wipeAllUserData() {
        viewModelScope.launch(Dispatchers.IO) {
            repo.wipeAllData()
            _toast.value = "本地全部数据已清除"
        }
    }

    fun exportIcs() {
        val state = uiState.value
        val res = state.result ?: return
        IcsShareHelper.exportScheduleIcs(appContext, state.profile, res, state.tracker.importedTrips)
            .onFailure { _toast.value = "导出失败：${it.message}" }
    }

    fun syncToSystemCalendar(calendarId: Long, calendarLabel: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val state = uiState.value
            val res = state.result ?: return@launch
            com.seansun.shentiejingsuan.data.SystemCalendarSyncHelper.syncToCalendar(
                context = appContext,
                calendarId = calendarId,
                profile = state.profile,
                result = res,
                importedTrips = state.tracker.importedTrips
            ).onSuccess { cnt ->
                _toast.value = "已同步 $cnt 条行程至「$calendarLabel」（含历史实乘）"
            }.onFailure { err ->
                _toast.value = "同步日历失败：${err.message}"
            }
        }
    }
}
