package ua.outage.volyn.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PowerOff
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ua.outage.volyn.domain.model.DaySchedule
import ua.outage.volyn.domain.model.DayStatus
import ua.outage.volyn.domain.model.HomeUiState
import ua.outage.volyn.domain.model.OutageInterval
import ua.outage.volyn.domain.model.PowerState
import ua.outage.volyn.domain.usecase.FormatScheduleTextUseCase
import ua.outage.volyn.ui.theme.AccentColor
import ua.outage.volyn.ui.theme.EmergencyColor
import ua.outage.volyn.ui.theme.LineColor
import ua.outage.volyn.ui.theme.OffColor
import ua.outage.volyn.ui.theme.OnColor
import ua.outage.volyn.ui.theme.SoonColor
import ua.outage.volyn.ui.theme.StaleColor
import ua.outage.volyn.ui.theme.TextMuted
import ua.outage.volyn.ui.theme.TextPrimary
import ua.outage.volyn.ui.theme.TextSecondary

private const val MINUTES_IN_DAY = 24 * 60

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: HomeScreenState,
    onRefresh: () -> Unit,
    onOpenAddresses: () -> Unit = {},
    onSwitchAddress: (String) -> Unit = {},
    onToggleNotifications: () -> Unit = {},
    onRequestExactAlarms: () -> Unit = {},
    notificationsEnabled: Boolean = true,
    notificationsPermissionGranted: Boolean = true,
    exactAlarmsAvailable: Boolean = true,
    format: FormatScheduleTextUseCase = FormatScheduleTextUseCase(),
    modifier: Modifier = Modifier,
) {
    val home = state.home
    PullToRefreshBox(
        isRefreshing = state.isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (home.queue == null) {
                OnboardingBody(format = format, onOpenAddresses = onOpenAddresses)
                return@Column
            }

            Header(
                home = home,
                onOpenAddresses = onOpenAddresses,
                notificationsEnabled = notificationsEnabled && notificationsPermissionGranted,
                onToggleNotifications = onToggleNotifications,
                format = format,
            )

            AddressChips(
                addresses = state.addresses,
                activeId = state.activeAddressId,
                format = format,
                onSwitch = onSwitchAddress,
                onAdd = onOpenAddresses,
            )

            Spacer(Modifier.height(4.dp))
            StatusHero(home = home, format = format)

            val banner = when {
                home.addressNote != null -> home.addressNote!! to SoonColor
                home.sourceError != null -> "Не вдалося оновити. Показано останній відомий графік." to SoonColor
                home.staleNote != null -> home.staleNote!! to StaleColor
                home.staleUpstreamNote != null -> home.staleUpstreamNote!! to SoonColor
                notificationsEnabled && notificationsPermissionGranted && !exactAlarmsAvailable ->
                    "Дозволити точні нагадування" to SoonColor
                else -> null
            }
            if (banner != null) {
                NoticeBanner(
                    text = banner.first,
                    color = banner.second,
                    icon = if (banner.second == StaleColor) Icons.Filled.WarningAmber else Icons.Filled.Info,
                    onClick = if (banner.first == "Дозволити точні нагадування") onRequestExactAlarms else null,
                )
            }
            DaySection(
                title = format.todayTitle(todayMinutes(home.today)),
                day = home.today,
                nowMinute = home.nowMinute,
                showNow = true,
                highlightStart = state.highlightStart,
                emptyText = format.noMoreToday(),
                format = format,
            )

            PastSection(home = home, format = format)

            DaySection(
                title = format.tomorrowTitle(tomorrowMinutes(home.tomorrow)),
                day = home.tomorrow,
                nowMinute = null,
                showNow = false,
                highlightStart = state.highlightStart,
                emptyText = format.notPublished(shortDate(home.tomorrowDay)),
                format = format,
            )

            Text(
                text = home.scheduleUpdatedLabel ?: home.lastUpdatedLabel,
                style = MaterialTheme.typography.labelMedium,
                color = TextMuted,
                modifier = Modifier.padding(top = 8.dp),
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun Header(
    home: HomeUiState,
    onOpenAddresses: () -> Unit,
    notificationsEnabled: Boolean,
    onToggleNotifications: () -> Unit,
    format: FormatScheduleTextUseCase,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = home.city.orEmpty(),
                style = MaterialTheme.typography.labelMedium,
                color = TextMuted,
                modifier = Modifier
                    .weight(1f)
                    .clickable { onOpenAddresses() },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            home.queueCode?.let {
                Text(
                    text = format.queueLabel(it),
                    style = MaterialTheme.typography.labelMedium,
                    color = TextSecondary,
                    modifier = Modifier
                        .background(LineColor, RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
            IconButton(onClick = onToggleNotifications, modifier = Modifier.size(44.dp)) {
                Icon(
                    imageVector = if (notificationsEnabled) Icons.Filled.NotificationsActive
                    else Icons.Filled.NotificationsOff,
                    contentDescription = if (notificationsEnabled) "Вимкнути нагадування"
                    else "Увімкнути нагадування",
                    tint = if (notificationsEnabled) AccentColor else TextMuted,
                )
            }
        }
        Text(
            text = home.streetLine.orEmpty(),
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clickable { onOpenAddresses() },
        )
    }
}

@Composable
private fun StatusHero(home: HomeUiState, format: FormatScheduleTextUseCase) {
    val (label, color, icon) = when (home.state) {
        PowerState.POWER_ON -> Triple("СВІТЛО Є", OnColor, Icons.Filled.Bolt)
        PowerState.OUTAGE_SOON -> Triple("ВІДКЛЮЧЕННЯ ЧЕРЕЗ", SoonColor, Icons.Filled.Schedule)
        PowerState.OUTAGE_ACTIVE -> Triple("ВІДКЛЮЧЕННЯ ТРИВАЄ", OffColor, Icons.Filled.PowerOff)
        PowerState.EMERGENCY -> Triple("АВАРІЙНЕ ВІДКЛЮЧЕННЯ", EmergencyColor, Icons.Filled.WarningAmber)
        PowerState.NO_DATA -> Triple("ДАНІ ВІДСУТНІ", TextMuted, Icons.Filled.Info)
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(26.dp))
            Spacer(Modifier.size(10.dp))
            Text(
                text = label,
                style = if (label.length > 16) MaterialTheme.typography.headlineMedium
                else MaterialTheme.typography.headlineLarge,
                color = color,
            )
        }
        if (home.countdown != null) {
            home.countdownCaption?.let {
                Text(text = it, style = MaterialTheme.typography.bodyLarge, color = TextSecondary)
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = home.countdown!!,
                    style = MaterialTheme.typography.displayLarge,
                    color = if (home.state == PowerState.OUTAGE_ACTIVE) OnColor else SoonColor,
                )
                home.endLabel?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextSecondary,
                        modifier = Modifier.padding(bottom = 10.dp, start = 12.dp),
                    )
                }
            }
        } else if (home.emergencyNote != null) {
            Text(text = home.emergencyNote!!, style = MaterialTheme.typography.bodyLarge, color = EmergencyColor)
        }
    }
}

@Composable
private fun DaySection(
    title: String,
    day: DaySchedule?,
    nowMinute: Int?,
    showNow: Boolean,
    highlightStart: Int?,
    emptyText: String,
    format: FormatScheduleTextUseCase,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text = title, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
        val published = day?.status == DayStatus.PUBLISHED
        if (!published) {
            Text(text = emptyText, style = MaterialTheme.typography.bodyLarge, color = TextMuted)
            return@Column
        }
        val rows = if (showNow && nowMinute != null) {
            day.intervals.filter { it.endMinuteOfDay > nowMinute }
        } else {
            day.intervals
        }
        if (rows.isEmpty()) {
            Text(text = emptyText, style = MaterialTheme.typography.bodyLarge, color = TextMuted)
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                rows.forEach { interval ->
                    IntervalRow(
                        interval = interval,
                        format = format,
                        highlighted = interval.startMinuteOfDay == highlightStart,
                        active = showNow && nowMinute != null && interval.contains(nowMinute),
                        muted = false,
                    )
                }
            }
            val lastEnd = rows.maxOfOrNull { it.endMinuteOfDay }
            if (lastEnd != null && lastEnd < MINUTES_IN_DAY) {
                Text(
                    text = format.dayEndsClear(lastEnd),
                    style = MaterialTheme.typography.labelMedium,
                    color = TextMuted,
                    modifier = Modifier.padding(start = 23.dp),
                )
            }
        }
    }
}

@Composable
private fun PastSection(home: HomeUiState, format: FormatScheduleTextUseCase) {
    val now = home.nowMinute
    val past = home.today?.intervals?.filter { it.endMinuteOfDay <= now }.orEmpty()
    if (past.isEmpty()) return
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (expanded) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = TextMuted,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.size(6.dp))
            Text(
                text = format.pastHeader(past.size),
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                past.forEach { interval ->
                    IntervalRow(
                        interval = interval,
                        format = format,
                        highlighted = false,
                        active = false,
                        muted = true,
                    )
                }
            }
        }
    }
}

@Composable
private fun IntervalRow(
    interval: OutageInterval,
    format: FormatScheduleTextUseCase,
    highlighted: Boolean,
    active: Boolean,
    muted: Boolean,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (highlighted) Modifier
                    .border(1.dp, AccentColor, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                else Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(34.dp)
                .background(
                    if (active) OffColor else LineColor,
                    RoundedCornerShape(2.dp),
                ),
        )
        Spacer(Modifier.size(12.dp))
        Text(
            text = format.timeRange(interval),
            style = MaterialTheme.typography.titleMedium,
            color = when {
                active -> OffColor
                muted -> TextMuted
                else -> TextPrimary
            },
            modifier = Modifier.weight(1f),
        )
        if (active) {
            Text(
                text = format.activeStatus(),
                style = MaterialTheme.typography.labelMedium,
                color = OffColor,
                modifier = Modifier
                    .background(OffColor.copy(alpha = 0.14f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
            Spacer(Modifier.size(8.dp))
        }
        Text(
            text = format.duration(interval.durationMinutes),
            style = MaterialTheme.typography.labelLarge,
            color = if (muted) TextMuted else TextSecondary,
        )
    }
}

@Composable
private fun NoticeBanner(
    text: String,
    color: Color,
    icon: ImageVector,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .border(1.dp, LineColor, RoundedCornerShape(8.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
        Spacer(Modifier.size(8.dp))
        Text(text = text, style = MaterialTheme.typography.bodyLarge, color = color)
    }
}

@Composable
private fun OnboardingBody(
    format: FormatScheduleTextUseCase,
    onOpenAddresses: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Filled.Bolt, contentDescription = null, tint = OnColor, modifier = Modifier.size(48.dp))
        Spacer(Modifier.height(16.dp))
        Text(
            text = format.addressPrompt(),
            style = MaterialTheme.typography.headlineMedium,
            color = TextPrimary,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Місто, вулиця і будинок — черга визначиться сама",
            style = MaterialTheme.typography.bodyLarge,
            color = TextSecondary,
        )
        Spacer(Modifier.height(24.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .background(AccentColor, RoundedCornerShape(12.dp))
                .clickable { onOpenAddresses() },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = format.addressesTitle(),
                style = MaterialTheme.typography.labelLarge,
                color = androidx.compose.ui.graphics.Color(0xFF000000),
            )
        }
    }
}

private fun todayMinutes(day: DaySchedule?): Int? =
    day?.takeIf { it.status == DayStatus.PUBLISHED }
        ?.intervals?.sumOf { it.durationMinutes }

private fun tomorrowMinutes(day: DaySchedule?): Int? =
    day?.takeIf { it.status == DayStatus.PUBLISHED }
        ?.intervals?.sumOf { it.durationMinutes }

private fun shortDate(day: kotlinx.datetime.LocalDate?): String =
    day?.let {
        "${it.dayOfMonth.toString().padStart(2, '0')}.${it.monthNumber.toString().padStart(2, '0')}"
    } ?: "—"
