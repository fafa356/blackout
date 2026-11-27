package ua.outage.volyn.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import ua.outage.volyn.domain.widget.WidgetRefresher

class GlanceWidgetRefresher(private val context: Context) : WidgetRefresher {
    override suspend fun refresh() {
        CompactOutageWidget().updateAll(context)
        MediumOutageWidget().updateAll(context)
    }
}
