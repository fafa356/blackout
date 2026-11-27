package ua.outage.volyn

import android.app.Application
import android.content.Context
import androidx.work.Configuration
import org.koin.android.ext.koin.androidContext
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import org.koin.core.context.startKoin
import ua.outage.volyn.di.appModule
import ua.outage.volyn.worker.OutageWorkerFactory
import ua.outage.volyn.worker.schedulePeriodicSync

/**
 * Configuration.Provider is the supported way to inject a custom WorkerFactory:
 * the WorkManager App Startup initializer reads this configuration, so WorkManager
 * is initialized exactly once — no manual WorkManager.initialize() call needed.
 */
class VolynOutageApp : Application(), Configuration.Provider, KoinComponent {

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        // App Startup providers run before Application.onCreate(), so Koin must be ready.
        startKoin {
            androidContext(this@VolynOutageApp)
            modules(appModule)
        }
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(OutageWorkerFactory(get(), get(), get()))
            .build()

    override fun onCreate() {
        super.onCreate()
        schedulePeriodicSync(this)
    }
}
