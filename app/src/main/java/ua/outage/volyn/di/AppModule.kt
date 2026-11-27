package ua.outage.volyn.di

import androidx.room.Room
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.viewmodel.dsl.viewModel
import org.koin.dsl.module
import ua.outage.volyn.data.local.AppDatabase
import ua.outage.volyn.data.local.SettingsRepositoryImpl
import ua.outage.volyn.debug.DebugSampleSeeder
import ua.outage.volyn.debug.DebugSampleSeederImpl
import ua.outage.volyn.data.remote.KtorOfficialFormDataSource
import ua.outage.volyn.data.remote.KtorOfficialOptionsDataSource
import ua.outage.volyn.data.remote.OfficialFormDataSource
import ua.outage.volyn.data.remote.KtorOutageApi
import ua.outage.volyn.data.remote.OfficialOptionsDataSource
import ua.outage.volyn.data.remote.SvitloFeedMapper
import ua.outage.volyn.data.remote.OutageApi
import ua.outage.volyn.data.remote.RemoteFeedDataSource
import ua.outage.volyn.data.repository.ScheduleRepositoryImpl
import ua.outage.volyn.domain.alerts.AlarmScheduler
import ua.outage.volyn.domain.alerts.AlertPlanner
import ua.outage.volyn.domain.repository.Clock
import ua.outage.volyn.domain.repository.ScheduleChangeNotifier
import ua.outage.volyn.domain.widget.WidgetRefresher
import ua.outage.volyn.domain.repository.ScheduleRepository
import ua.outage.volyn.domain.repository.SettingsRepository
import ua.outage.volyn.domain.time.SystemClock
import ua.outage.volyn.domain.time.tickEveryMinute
import ua.outage.volyn.domain.usecase.FormatScheduleTextUseCase
import ua.outage.volyn.domain.usecase.ObserveHomeStateUseCase
import ua.outage.volyn.domain.usecase.ResolvePowerStateUseCase
import ua.outage.volyn.ui.home.HomeViewModel
import ua.outage.volyn.worker.AndroidAlarmScheduler
import ua.outage.volyn.worker.AndroidScheduleChangeNotifier
import ua.outage.volyn.widget.GlanceWidgetRefresher
import ua.outage.volyn.widget.WidgetStateMapper
import java.time.ZonedDateTime

val appModule = module {
    single {
        Room.databaseBuilder(androidContext(), AppDatabase::class.java, "outage.db")
            .addMigrations(*AppDatabase.MIGRATIONS)
            .build()
    }
    single { get<AppDatabase>().scheduleDao() }
    single { get<AppDatabase>().queueDao() }
    single { get<AppDatabase>().syncMetaDao() }
    single { get<AppDatabase>().addressDao() }

    single {
        Json {
            ignoreUnknownKeys = true
            isLenient = false
            explicitNulls = false
        }
    }
    single<OutageApi> { KtorOutageApi() }
    single<OfficialOptionsDataSource> { KtorOfficialOptionsDataSource(get()) }
    single<OfficialFormDataSource> { KtorOfficialFormDataSource() }
    single { SvitloFeedMapper() }
    single { RemoteFeedDataSource(get(), get(), get()) }

    single<Clock> { SystemClock() }
    single<Flow<ZonedDateTime>> { tickEveryMinute(get<Clock>()) }

    single<ScheduleChangeNotifier> { AndroidScheduleChangeNotifier(androidContext()) }
    single<ScheduleRepository> { ScheduleRepositoryImpl(get(), get(), get(), get(), get(), get(), get(), get(), get()) }
    single<SettingsRepository> { SettingsRepositoryImpl(androidContext(), get()) }

    single { ResolvePowerStateUseCase() }
    single { FormatScheduleTextUseCase() }
    single { ObserveHomeStateUseCase(get(), get(), get(), get(), get()) }

    single<DebugSampleSeeder> { DebugSampleSeederImpl(get(), get()) }

    single { AlertPlanner() }
    single<AlarmScheduler> { AndroidAlarmScheduler(androidContext(), get(), get(), get(), get()) }

    single { WidgetStateMapper(get()) }
    single<WidgetRefresher> { GlanceWidgetRefresher(androidContext()) }

    viewModel { HomeViewModel(get(), get(), get(), get(), get(), get(), get(), get()) }
}
