package ua.outage.volyn.ui.home

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ua.outage.volyn.data.remote.AddressFormState
import ua.outage.volyn.data.remote.AddressQueueRow
import ua.outage.volyn.data.remote.HouseNormalizer
import ua.outage.volyn.data.remote.OfficialFormDataSource
import ua.outage.volyn.data.remote.OfficialFormParser
import ua.outage.volyn.debug.DebugSampleSeeder
import ua.outage.volyn.domain.alerts.AlarmScheduler
import ua.outage.volyn.domain.model.AddressProfile
import ua.outage.volyn.domain.model.HomeUiState
import ua.outage.volyn.domain.model.Queue
import ua.outage.volyn.domain.repository.ScheduleRepository
import ua.outage.volyn.domain.repository.SettingsRepository
import ua.outage.volyn.domain.time.SyncSchedule
import ua.outage.volyn.domain.usecase.FormatScheduleTextUseCase
import ua.outage.volyn.domain.usecase.ObserveHomeStateUseCase
import ua.outage.volyn.domain.widget.WidgetRefresher
import java.util.UUID

enum class AddressStep { LIST, ADD, HOUSE, NAME }

data class AddressSheetState(
    val open: Boolean = false,
    val step: AddressStep = AddressStep.LIST,
    val editId: String? = null,
    val city: String = "",
    val street: String = "",
    val house: String = "",
    val label: String = "",
    val candidates: List<AddressQueueRow> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
    val noMatch: Boolean = false,
    val manualQueueId: String? = null,
) {
    companion object {
        /** Editing must keep the queue resolved earlier — otherwise saving a name
         * would clear the selected queue and drop the user back to onboarding. */
        fun forEdit(profile: AddressProfile) = AddressSheetState(
            open = true,
            step = AddressStep.NAME,
            editId = profile.id,
            city = profile.city,
            street = profile.street,
            house = profile.house,
            label = profile.label,
            manualQueueId = profile.queueId,
            noMatch = profile.queueId == null && !profile.isExempt,
        )
    }
}

data class HomeScreenState(
    val home: HomeUiState = HomeUiState.EMPTY,
    val isRefreshing: Boolean = false,
    val highlightStart: Int? = null,
    val notificationsEnabled: Boolean = true,
    val addresses: List<AddressProfile> = emptyList(),
    val activeAddressId: String? = null,
    val queues: List<Queue> = emptyList(),
    val addressSheet: AddressSheetState = AddressSheetState(),
)

class HomeViewModel(
    observeHome: ObserveHomeStateUseCase,
    private val repository: ScheduleRepository,
    private val settings: SettingsRepository,
    private val formSource: OfficialFormDataSource,
    private val format: FormatScheduleTextUseCase,
    debugSeeder: DebugSampleSeeder,
    private val alarmScheduler: AlarmScheduler,
    private val widgetRefresher: WidgetRefresher,
) : ViewModel() {

    private val isRefreshing = MutableStateFlow(false)
    private val highlightStart = MutableStateFlow<Int?>(null)
    private val sheet = MutableStateFlow(AddressSheetState())

    private val controls = combine(
        listOf<Flow<Any?>>(
            isRefreshing,
            highlightStart,
            sheet,
            settings.observeNotificationsEnabled(),
            settings.observeAddresses(),
            settings.observeActiveAddress(),
            repository.observeAllQueues(),
        ),
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        ControlState(
            refreshing = values[0] as Boolean,
            highlight = values[1] as Int?,
            sheet = values[2] as AddressSheetState,
            notifications = values[3] as Boolean,
            addresses = values[4] as List<AddressProfile>,
            active = values[5] as AddressProfile?,
            queues = values[6] as List<Queue>,
        )
    }

    val uiState: kotlinx.coroutines.flow.StateFlow<HomeScreenState> = combine(
        observeHome(),
        controls,
    ) { home, control ->
        HomeScreenState(
            home = home,
            isRefreshing = control.refreshing,
            highlightStart = control.highlight,
            notificationsEnabled = control.notifications,
            addresses = control.addresses,
            activeAddressId = control.active?.id,
            queues = control.queues,
            addressSheet = control.sheet,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeScreenState())

    init {
        viewModelScope.launch { debugSeeder.seedIfNeeded() }
    }

    fun refresh() = viewModelScope.launch { runRefresh(manual = true) }

    /** ON_RESUME: a quick check only when the cache is older than 5 minutes.
     * Passive resume uses the normal 30-minute form gate — otherwise simply
     * opening the screen every few minutes would poll the official site. */
    fun refreshIfStale() = viewModelScope.launch {
        val last = repository.observeSyncMeta().first().lastFetchedAt
        val stale = last == null ||
            System.currentTimeMillis() - last.toEpochMilliseconds() >=
            SyncSchedule.RESUME_CHECK_MINUTES * 60_000L
        if (stale) {
            runRefresh(manual = false)
        } else {
            alarmScheduler.reschedule()
            widgetRefresher.refresh()
        }
    }

    /** Exactly one dependent update per user action, even if the fetch failed. */
    private suspend fun runRefresh(manual: Boolean, forceForm: Boolean = false) {
        if (isRefreshing.value) return
        isRefreshing.value = true
        try {
            repository.sync(manual = manual, forceForm = forceForm)
        } finally {
            isRefreshing.value = false
            alarmScheduler.reschedule()
            widgetRefresher.refresh()
        }
    }

    fun toggleNotifications() = viewModelScope.launch {
        settings.setNotificationsEnabled(!settings.notificationsEnabled())
        alarmScheduler.reschedule()
        widgetRefresher.refresh()
    }

    fun rescheduleAlarms() = viewModelScope.launch { alarmScheduler.reschedule() }
    fun refreshWidgets() = viewModelScope.launch { widgetRefresher.refresh() }

    // --- Address sheet ----------------------------------------------------

    fun openAddresses() {
        sheet.value = AddressSheetState(open = true, step = AddressStep.LIST)
    }

    fun editAddress(profile: AddressProfile) {
        sheet.value = AddressSheetState.forEdit(profile)
    }

    fun startAdd() {
        sheet.value = AddressSheetState(open = true, step = AddressStep.ADD)
    }

    fun closeAddresses() {
        sheet.value = sheet.value.copy(open = false)
    }

    fun setCity(value: String) { sheet.value = sheet.value.copy(city = value) }
    fun setStreet(value: String) { sheet.value = sheet.value.copy(street = value) }
    fun setLabel(value: String) { sheet.value = sheet.value.copy(label = value) }

    fun findAddress(city: String, street: String) = viewModelScope.launch {
        if (city.isBlank() || street.isBlank()) {
            sheet.value = sheet.value.copy(error = format.addressNotFound(), noMatch = true)
            return@launch
        }
        sheet.value = sheet.value.copy(
            loading = true,
            error = null,
            noMatch = false,
            manualQueueId = null,
        )
        try {
            val response = formSource.fetchAddressQueues(city.trim(), street.trim())
            val parsed = OfficialFormParser.parseAddressQueues(response.html)
            when (parsed.state) {
                AddressFormState.OK -> sheet.value = sheet.value.copy(
                    step = AddressStep.HOUSE,
                    candidates = parsed.rows,
                    house = "",
                )
                AddressFormState.NO_MATCH -> sheet.value = sheet.value.copy(
                    error = format.addressNotFound(),
                    noMatch = true,
                )
                else -> sheet.value = sheet.value.copy(error = format.addressFormUnavailable())
            }
        } finally {
            sheet.value = sheet.value.copy(loading = false)
        }
    }

    fun pickHouse(house: String) {
        val state = sheet.value
        val normalized = HouseNormalizer.normalize(house)
        val row = state.candidates.firstOrNull { it.houses.any { it in normalized } }
        sheet.value = state.copy(
            step = AddressStep.NAME,
            house = house.trim(),
            manualQueueId = row?.queueId,
            label = "${state.street.trim()}, ${house.trim()}",
        )
    }

    /** Option A: only available when the form cannot resolve the address at all. */
    fun pickManualQueue(queueId: String) {
        sheet.value = sheet.value.copy(manualQueueId = queueId, step = AddressStep.NAME)
    }

    fun saveAddress() = viewModelScope.launch {
        val state = sheet.value
        if (state.label.isBlank() || state.city.isBlank() || state.street.isBlank()) {
            sheet.value = state.copy(error = format.addressNotFound())
            return@launch
        }
        val queueId = state.manualQueueId
        val profile = AddressProfile(
            id = state.editId ?: UUID.randomUUID().toString(),
            label = state.label.trim(),
            city = state.city.trim(),
            street = state.street.trim(),
            house = state.house.trim(),
            queueId = queueId,
            gpvQueueCode = queueId?.substringAfter(':'),
            isExempt = queueId == null && !state.noMatch,
            verifiedAt = kotlinx.datetime.Instant.fromEpochMilliseconds(
                java.time.Instant.now().toEpochMilli(),
            ),
        )
        settings.saveAddress(profile)
        selectQueue(queueId, profile.city)
        sheet.value = AddressSheetState()
        runRefresh(manual = true, forceForm = true)
    }

    fun switchAddress(id: String) = viewModelScope.launch {
        if (id == settings.activeAddress()?.id) return@launch
        settings.setActiveAddress(id)
        val profile = settings.activeAddress() ?: return@launch
        selectQueue(profile.queueId, profile.city)
        sheet.value = AddressSheetState()
        runRefresh(manual = true, forceForm = true)
    }

    fun renameAddress(id: String, label: String) = viewModelScope.launch {
        if (label.isNotBlank()) settings.renameAddress(id, label.trim())
    }

    fun deleteAddress(id: String) = viewModelScope.launch {
        settings.deleteAddress(id)
        val next = settings.activeAddress()
        selectQueue(next?.queueId, next?.city.orEmpty())
        alarmScheduler.reschedule()
        widgetRefresher.refresh()
    }

    /** Deep link: outage://queue/{queueId}?day=...&highlightStart=... */
    fun handleDeepLink(uri: Uri?) {
        if (uri == null) return
        val queueId = uri.pathSegments.firstOrNull()
        val start = uri.getQueryParameter("highlightStart")?.toIntOrNull()
        highlightStart.value = start
        if (queueId.isNullOrBlank()) return
        viewModelScope.launch {
            // Never adopt a queue that no saved address resolves to: the queue is
            // derived from the address, not the other way round.
            val address = addressForQueue(settings.observeAddresses().first(), queueId) ?: return@launch
            if (address.id != settings.activeAddress()?.id) {
                settings.setActiveAddress(address.id)
            }
            selectQueue(queueId, address.city)
            alarmScheduler.reschedule()
            widgetRefresher.refresh()
        }
    }

    /** The queue may not be in the local catalogue yet (e.g. a fresh install or
     * debug build), so seed it from the form result before selecting it. */
    private suspend fun selectQueue(queueId: String?, localityName: String) {
        if (queueId == null) {
            settings.clearSelectedQueue()
            return
        }
        val known = repository.observeAllQueues().first().firstOrNull { it.id == queueId }
        val queue = known ?: ua.outage.volyn.domain.model.Queue(
            id = queueId,
            operator = ua.outage.volyn.domain.model.OperatorId.VOLYNOBLENERGO,
            code = queueId.substringAfter(':'),
            localityName = localityName,
        ).also { repository.seedQueues(listOf(it)) }
        settings.setSelectedQueue(queue)
    }

    private data class ControlState(
        val refreshing: Boolean,
        val highlight: Int?,
        val sheet: AddressSheetState,
        val notifications: Boolean,
        val addresses: List<AddressProfile>,
        val active: AddressProfile?,
        val queues: List<Queue>,
    )
}
