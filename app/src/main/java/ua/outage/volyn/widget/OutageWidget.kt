package ua.outage.volyn.widget

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import ua.outage.volyn.MainActivity
import ua.outage.volyn.domain.model.HomeUiState
import ua.outage.volyn.domain.usecase.ObserveHomeStateUseCase
import ua.outage.volyn.ui.theme.EmergencyColor
import ua.outage.volyn.ui.theme.LineColor
import ua.outage.volyn.ui.theme.OffColor
import ua.outage.volyn.ui.theme.OnColor
import ua.outage.volyn.ui.theme.SoonColor
import ua.outage.volyn.ui.theme.StaleColor
import ua.outage.volyn.ui.theme.TextMuted
import ua.outage.volyn.ui.theme.TextPrimary
import ua.outage.volyn.ui.theme.TextSecondary

private val DeepLinkKey = ActionParameters.Key<String>("deep_link")

private fun cp(color: Color) = ColorProvider(color)

private fun statusColor(state: WidgetUiState): Color = when (state.statusLabel) {
    "СВІТЛО Є" -> OnColor
    "ВІДКЛЮЧЕННЯ ТРИВАЄ" -> OffColor
    "ВІДКЛЮЧЕННЯ ЧЕРЕЗ" -> SoonColor
    "АВАРІЙНЕ ВІДКЛЮЧЕННЯ" -> EmergencyColor
    else -> StaleColor
}

abstract class BaseWidget : GlanceAppWidget(), KoinComponent {
    override suspend fun provideGlance(context: android.content.Context, id: GlanceId) {
        val observe: ObserveHomeStateUseCase = get()
        val mapper: WidgetStateMapper = get()
        val flow = observe()
        provideContent {
            val home by flow.collectAsState(HomeUiState.EMPTY)
            val state = mapper.map(home)
            val modifier = GlanceModifier.clickable(
                actionStartActivity(
                    MainActivity::class.java,
                    actionParametersOf(DeepLinkKey to state.deepLink),
                ),
            )
            if (compact) CompactBody(state, modifier) else MediumBody(state, modifier)
        }
    }

    protected abstract val compact: Boolean
}

class CompactOutageWidget : BaseWidget() {
    override val compact = true
}

class MediumOutageWidget : BaseWidget() {
    override val compact = false
}

class CompactWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CompactOutageWidget()
}

class MediumWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MediumOutageWidget()
}

@Composable
private fun CompactBody(state: WidgetUiState, modifier: GlanceModifier) {
    Column(modifier = modifier.fillMaxWidth().padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text = state.statusIcon, style = TextStyle(color = cp(statusColor(state)), fontSize = 20.sp))
            Text(
                text = state.statusLabel,
                style = TextStyle(color = cp(statusColor(state)), fontSize = 15.sp, fontWeight = FontWeight.Bold),
                modifier = GlanceModifier.padding(start = 6.dp),
            )
        }
        // Countdown gets its own line: 2x1 is too narrow for label + 5-digit timer.
        if (state.countdown != null) {
            Text(
                text = state.countdown!!,
                style = TextStyle(color = cp(SoonColor), fontSize = 24.sp, fontWeight = FontWeight.Bold),
                modifier = GlanceModifier.fillMaxWidth().padding(top = 2.dp),
            )
        }
        Text(
            text = state.compactDetail,
            style = TextStyle(color = cp(if (state.note != null) StaleColor else TextSecondary), fontSize = 11.sp),
            modifier = GlanceModifier.fillMaxWidth().padding(top = 2.dp),
        )
        state.tomorrowTotalLabel?.let {
            Text(
                text = it,
                style = TextStyle(color = cp(TextMuted), fontSize = 11.sp),
                modifier = GlanceModifier.fillMaxWidth().padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun MediumBody(state: WidgetUiState, modifier: GlanceModifier) {
    Column(modifier = modifier.fillMaxWidth().padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text = state.statusIcon, style = TextStyle(color = cp(statusColor(state)), fontSize = 22.sp))
            Text(
                text = state.statusLabel,
                style = TextStyle(color = cp(statusColor(state)), fontSize = 18.sp, fontWeight = FontWeight.Bold),
                modifier = GlanceModifier.padding(start = 8.dp),
            )
        }
        if (state.countdown != null) {
            state.countdownCaption?.let {
                Text(text = it, style = TextStyle(color = cp(TextSecondary), fontSize = 12.sp))
            }
            Text(
                text = state.countdown!!,
                style = TextStyle(color = cp(SoonColor), fontSize = 36.sp, fontWeight = FontWeight.Bold),
            )
        }
        Text(text = state.header, style = TextStyle(color = cp(TextPrimary), fontSize = 13.sp))
        Box(
            GlanceModifier.fillMaxWidth().height(1.dp).background(cp(LineColor)),
        ) {}
        state.todayLabel?.let {
            Text(text = it, style = TextStyle(color = cp(TextPrimary), fontSize = 14.sp, fontWeight = FontWeight.Bold))
        }
        state.tomorrowLabel?.let {
            Text(text = it, style = TextStyle(color = cp(TextSecondary), fontSize = 13.sp))
        }
        state.tomorrowTotalLabel?.let {
            Text(text = it, style = TextStyle(color = cp(TextMuted), fontSize = 12.sp))
        }
        state.note?.let {
            Text(text = it, style = TextStyle(color = cp(StaleColor), fontSize = 12.sp))
        }
        Text(
            text = state.scheduleUpdatedLabel ?: state.lastUpdated,
            style = TextStyle(color = cp(TextMuted), fontSize = 12.sp),
        )
    }
}
